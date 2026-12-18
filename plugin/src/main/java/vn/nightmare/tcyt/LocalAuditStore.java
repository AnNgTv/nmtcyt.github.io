package vn.nightmare.tcyt;

import org.bukkit.plugin.java.JavaPlugin;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.Instant;

/** Small embedded SQLite audit log; no external database server is required. */
final class LocalAuditStore {
    private final JavaPlugin plugin;
    private final String jdbcUrl;

    LocalAuditStore(JavaPlugin plugin) {
        this.plugin = plugin;
        try {
            String configured = plugin.getConfig().getString("database.audit-file", "database/nightmarelink-audit.db");
            Path file = plugin.getDataFolder().toPath().resolve(configured).normalize();
            Files.createDirectories(file.getParent());
            this.jdbcUrl = "jdbc:sqlite:" + file;
            try (Connection connection = DriverManager.getConnection(jdbcUrl);
                 Statement statement = connection.createStatement()) {
                statement.execute("PRAGMA journal_mode=WAL");
                statement.execute("PRAGMA busy_timeout=5000");
                statement.execute("""
                    CREATE TABLE IF NOT EXISTS security_events (
                      id INTEGER PRIMARY KEY AUTOINCREMENT,
                      created_at TEXT NOT NULL,
                      username TEXT NOT NULL,
                      event_type TEXT NOT NULL,
                      details TEXT NOT NULL
                    )
                    """);
                statement.execute("CREATE INDEX IF NOT EXISTS idx_security_events_created_at ON security_events(created_at)");
                statement.execute("DELETE FROM security_events WHERE created_at < datetime('now', '-90 days')");
            }
            plugin.getLogger().info("SQLite audit database ready: " + file);
        } catch (Exception ex) {
            throw new IllegalStateException("Cannot initialize local SQLite audit database.", ex);
        }
    }

    void record(String username, String eventType, String details) {
        try (Connection connection = DriverManager.getConnection(jdbcUrl);
             PreparedStatement statement = connection.prepareStatement(
                 "INSERT INTO security_events(created_at, username, event_type, details) VALUES(?, ?, ?, ?)")) {
            statement.setString(1, Instant.now().toString());
            statement.setString(2, username);
            statement.setString(3, eventType);
            statement.setString(4, details);
            statement.executeUpdate();
        } catch (Exception ex) {
            plugin.getLogger().warning("Could not write local SQLite security audit entry: " + ex.getClass().getSimpleName());
        }
    }
}
