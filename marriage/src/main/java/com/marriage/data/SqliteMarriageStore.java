package com.marriage.data;

import org.bukkit.plugin.Plugin;

import java.io.File;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

/**
 * SQLite-backed marriage storage. In-memory map fronts the DB so all hot-path
 * reads are O(1) on the main server thread; writes enqueue to a background
 * writer that batches into transactions.
 *
 * Schema:
 *   marriages(player_a, player_b UNIQUE, role_a, role_b, married_at_millis)
 *     — one row per couple. Either player can look up via the in-memory map.
 *   bachelors(player PRIMARY KEY, until_millis)
 *     — short-lived divorced-title stamps. Purged on schedule.
 *
 * This file mirrors the cropfarm-paper SqliteCropStore architecture:
 *   - Direct driver instantiation (no DriverManager) to keep classloaders sane
 *     when multiple plugins each bundle sqlite-jdbc.
 *   - WAL journal mode + synchronous=NORMAL.
 *   - Native lib extracted under plugin data folder so two plugins don't race
 *     on the same temp DLL/SO path.
 *   - Async writer thread with batched-transaction commits.
 */
public final class SqliteMarriageStore implements MarriageStore {

    private static final int BATCH_MAX = 256;
    private static final long POLL_MS = 200L;

    private sealed interface WriteOp {
        record UpsertMarriage(Marriage marriage) implements WriteOp { }
        record DeleteMarriage(UUID a, UUID b) implements WriteOp { }
        record UpsertBachelor(UUID player, long untilMillis) implements WriteOp { }
        record DeleteBachelor(UUID player) implements WriteOp { }
        record PurgeBachelors(long cutoffMillis) implements WriteOp { }
    }

    private final Plugin plugin;
    private final File dbFile;

    // Hot-path maps. activeMarriages holds two entries per couple — one keyed
    // by each member — so partner lookups are a single get().
    private final Map<UUID, Marriage> activeMarriages = new ConcurrentHashMap<>();
    private final Map<UUID, Instant> bachelorUntil = new ConcurrentHashMap<>();

    private Connection connection;
    private PreparedStatement upsertMarriageStmt;
    private PreparedStatement deleteMarriageStmt;
    private PreparedStatement upsertBachelorStmt;
    private PreparedStatement deleteBachelorStmt;
    private PreparedStatement purgeBachelorsStmt;

    private final LinkedBlockingQueue<WriteOp> writeQueue = new LinkedBlockingQueue<>();
    private Thread writerThread;
    private volatile boolean running = true;

    public SqliteMarriageStore(Plugin plugin, File dbFile) {
        this.plugin = plugin;
        this.dbFile = dbFile;
    }

    public void open() throws SQLException {
        File parent = dbFile.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();

        File nativeDir = new File(plugin.getDataFolder(), ".native");
        if (!nativeDir.exists()) nativeDir.mkdirs();
        System.setProperty("org.sqlite.tmpdir", nativeDir.getAbsolutePath());

        Driver driver = loadDriver();
        Properties props = new Properties();
        connection = driver.connect("jdbc:sqlite:" + dbFile.getAbsolutePath(), props);
        if (connection == null) {
            throw new SQLException("Driver returned null connection for jdbc:sqlite:"
                    + dbFile.getAbsolutePath());
        }

        try (Statement s = connection.createStatement()) {
            s.execute("PRAGMA journal_mode=WAL;");
            s.execute("PRAGMA synchronous=NORMAL;");
            s.execute(
                    "CREATE TABLE IF NOT EXISTS marriages (" +
                    "  player_a TEXT PRIMARY KEY," +
                    "  player_b TEXT NOT NULL UNIQUE," +
                    "  role_a   TEXT NOT NULL," +
                    "  role_b   TEXT NOT NULL," +
                    "  married_at_millis INTEGER NOT NULL" +
                    ")");
            s.execute(
                    "CREATE TABLE IF NOT EXISTS bachelors (" +
                    "  player TEXT PRIMARY KEY," +
                    "  until_millis INTEGER NOT NULL" +
                    ")");
        }

        upsertMarriageStmt = connection.prepareStatement(
                "INSERT INTO marriages(player_a, player_b, role_a, role_b, married_at_millis) " +
                "VALUES(?, ?, ?, ?, ?) " +
                "ON CONFLICT(player_a) DO UPDATE SET " +
                "  player_b=excluded.player_b, role_a=excluded.role_a, " +
                "  role_b=excluded.role_b, married_at_millis=excluded.married_at_millis");
        deleteMarriageStmt = connection.prepareStatement(
                "DELETE FROM marriages WHERE player_a=? OR player_b=?");
        upsertBachelorStmt = connection.prepareStatement(
                "INSERT INTO bachelors(player, until_millis) VALUES(?, ?) " +
                "ON CONFLICT(player) DO UPDATE SET until_millis=excluded.until_millis");
        deleteBachelorStmt = connection.prepareStatement(
                "DELETE FROM bachelors WHERE player=?");
        purgeBachelorsStmt = connection.prepareStatement(
                "DELETE FROM bachelors WHERE until_millis <= ?");

        loadAllIntoCache();

        writerThread = new Thread(this::writerLoop, "Marriage-DB-Writer");
        writerThread.setDaemon(false);
        writerThread.start();
    }

    private static Driver loadDriver() throws SQLException {
        try {
            Class<?> driverClass = Class.forName("org.sqlite.JDBC");
            return (Driver) driverClass.getDeclaredConstructor().newInstance();
        } catch (ClassNotFoundException e) {
            throw new SQLException("SQLite JDBC driver not on classpath", e);
        } catch (ReflectiveOperationException e) {
            throw new SQLException("Cannot instantiate SQLite JDBC driver", e);
        }
    }

    private void loadAllIntoCache() throws SQLException {
        try (Statement s = connection.createStatement();
             ResultSet rs = s.executeQuery(
                     "SELECT player_a, player_b, role_a, role_b, married_at_millis FROM marriages")) {
            while (rs.next()) {
                UUID a = UUID.fromString(rs.getString(1));
                UUID b = UUID.fromString(rs.getString(2));
                Role roleA = Role.valueOf(rs.getString(3));
                Role roleB = Role.valueOf(rs.getString(4));
                Instant when = Instant.ofEpochMilli(rs.getLong(5));
                Marriage m = new Marriage(a, b, roleA, roleB, when);
                activeMarriages.put(a, m);
                activeMarriages.put(b, m);
            }
        }
        try (Statement s = connection.createStatement();
             ResultSet rs = s.executeQuery("SELECT player, until_millis FROM bachelors")) {
            while (rs.next()) {
                UUID p = UUID.fromString(rs.getString(1));
                bachelorUntil.put(p, Instant.ofEpochMilli(rs.getLong(2)));
            }
        }
    }

    @Override
    public Marriage marriageOf(UUID player) {
        return activeMarriages.get(player);
    }

    @Override
    public Collection<Marriage> all() {
        // The map double-stores each marriage (one entry per partner). Dedup
        // by identity (every couple is the same Marriage record on both sides).
        java.util.Set<Marriage> uniq = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        uniq.addAll(activeMarriages.values());
        return new ArrayList<>(uniq);
    }

    @Override
    public synchronized Marriage create(UUID a, UUID b, Role roleA, Role roleB, Instant when) {
        Marriage m = new Marriage(a, b, roleA, roleB, when);
        activeMarriages.put(a, m);
        activeMarriages.put(b, m);
        writeQueue.offer(new WriteOp.UpsertMarriage(m));
        return m;
    }

    @Override
    public synchronized Marriage createIfAbsent(UUID a, UUID b, Role roleA, Role roleB, Instant when) {
        if (activeMarriages.containsKey(a) || activeMarriages.containsKey(b)) return null;
        return create(a, b, roleA, roleB, when);
    }

    @Override
    public synchronized Marriage divorce(UUID player) {
        Marriage m = activeMarriages.remove(player);
        if (m == null) return null;
        activeMarriages.remove(m.partnerOf(player));
        writeQueue.offer(new WriteOp.DeleteMarriage(m.a(), m.b()));
        return m;
    }

    @Override
    public void stampBachelor(UUID player, Instant until) {
        bachelorUntil.put(player, until);
        writeQueue.offer(new WriteOp.UpsertBachelor(player, until.toEpochMilli()));
    }

    @Override
    public void clearBachelor(UUID player) {
        if (bachelorUntil.remove(player) != null) {
            writeQueue.offer(new WriteOp.DeleteBachelor(player));
        }
    }

    @Override
    public Instant bachelorUntil(UUID player) {
        return bachelorUntil.get(player);
    }

    @Override
    public void purgeExpiredBachelors(Instant now) {
        long cutoff = now.toEpochMilli();
        bachelorUntil.entrySet().removeIf(e -> e.getValue().toEpochMilli() <= cutoff);
        writeQueue.offer(new WriteOp.PurgeBachelors(cutoff));
    }

    @Override
    public synchronized void close() {
        running = false;
        if (writerThread != null) {
            writerThread.interrupt();
            try { writerThread.join(5000); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }
        drainQueueOnce();
        closeStatementSilently(upsertMarriageStmt);
        closeStatementSilently(deleteMarriageStmt);
        closeStatementSilently(upsertBachelorStmt);
        closeStatementSilently(deleteBachelorStmt);
        closeStatementSilently(purgeBachelorsStmt);
        try { if (connection != null && !connection.isClosed()) connection.close(); }
        catch (SQLException ignored) { }
    }

    private static void closeStatementSilently(PreparedStatement s) {
        try { if (s != null) s.close(); } catch (SQLException ignored) { }
    }

    // -----------------------------------------------------------------
    // Writer thread
    // -----------------------------------------------------------------

    private void writerLoop() {
        while (running) {
            try {
                WriteOp first = writeQueue.poll(POLL_MS, TimeUnit.MILLISECONDS);
                if (first == null) continue;
                applyBatch(first);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Throwable t) {
                plugin.getLogger().log(Level.SEVERE,
                        "Unhandled exception in Marriage DB writer — continuing", t);
            }
        }
        drainQueueOnce();
    }

    private synchronized void applyBatch(WriteOp first) {
        if (first == null) return;
        List<WriteOp> batch = new ArrayList<>(BATCH_MAX);
        batch.add(first);
        writeQueue.drainTo(batch, BATCH_MAX - 1);

        boolean prevAutoCommit = true;
        try {
            prevAutoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            for (WriteOp op : batch) applyOne(op);
            connection.commit();
        } catch (SQLException ex) {
            try { connection.rollback(); } catch (SQLException ignored) { }
            plugin.getLogger().log(Level.SEVERE,
                    "Batch DB write failed (" + batch.size() + " ops) — rolled back", ex);
        } finally {
            try { connection.setAutoCommit(prevAutoCommit); } catch (SQLException ignored) { }
        }
    }

    private void drainQueueOnce() {
        WriteOp op = writeQueue.poll();
        while (op != null) {
            applyBatch(op);
            op = writeQueue.poll();
        }
    }

    private void applyOne(WriteOp op) throws SQLException {
        switch (op) {
            case WriteOp.UpsertMarriage u -> {
                Marriage m = u.marriage();
                upsertMarriageStmt.setString(1, m.a().toString());
                upsertMarriageStmt.setString(2, m.b().toString());
                upsertMarriageStmt.setString(3, m.roleA().name());
                upsertMarriageStmt.setString(4, m.roleB().name());
                upsertMarriageStmt.setLong(5, m.marriedAt().toEpochMilli());
                upsertMarriageStmt.executeUpdate();
            }
            case WriteOp.DeleteMarriage d -> {
                deleteMarriageStmt.setString(1, d.a().toString());
                deleteMarriageStmt.setString(2, d.b().toString());
                deleteMarriageStmt.executeUpdate();
            }
            case WriteOp.UpsertBachelor u -> {
                upsertBachelorStmt.setString(1, u.player().toString());
                upsertBachelorStmt.setLong(2, u.untilMillis());
                upsertBachelorStmt.executeUpdate();
            }
            case WriteOp.DeleteBachelor d -> {
                deleteBachelorStmt.setString(1, d.player().toString());
                deleteBachelorStmt.executeUpdate();
            }
            case WriteOp.PurgeBachelors p -> {
                purgeBachelorsStmt.setLong(1, p.cutoffMillis());
                purgeBachelorsStmt.executeUpdate();
            }
        }
    }

    @SuppressWarnings("unused")
    private Map<UUID, Marriage> snapshot() { return new HashMap<>(activeMarriages); }
}
