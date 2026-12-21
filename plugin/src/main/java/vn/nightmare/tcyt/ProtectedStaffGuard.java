package vn.nightmare.tcyt;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Protects reserved staff names through AuthMe only.
 * Premium ownership verification and premium auto-login belong to AuthMe Reloaded.
 * This class deliberately has no FastLogin dependency or premium-status check.
 */
public final class ProtectedStaffGuard implements Listener {
    private final JavaPlugin plugin;
    private final Set<String> protectedNames = ConcurrentHashMap.newKeySet();
    private final Set<String> configuredProtectedNames = ConcurrentHashMap.newKeySet();
    private final HttpClient http = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(5))
        .followRedirects(HttpClient.Redirect.NEVER)
        .build();
    private final String baseUrl;
    private final String pluginKey;
    private final LocalAuditStore auditStore;

    public ProtectedStaffGuard(JavaPlugin plugin) {
        this.plugin = plugin;
        this.baseUrl = plugin.getConfig().getString("api-base-url", "").replaceAll("/+$", "");
        this.pluginKey = plugin.getConfig().getString("plugin-key", "");
        this.auditStore = new LocalAuditStore(plugin);
        configuredProtectedNames.addAll(plugin.getConfig().getStringList("protected-staff.names").stream()
            .map(name -> name.toLowerCase(Locale.ROOT))
            .collect(Collectors.toSet()));
        protectedNames.addAll(configuredProtectedNames);

        long interval = Math.max(30, plugin.getConfig().getLong("protected-staff.refresh-seconds", 60));
        Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, this::refreshProtectedNames, 40L, interval * 20L);
    }

    private boolean isProtected(String name) {
        return protectedNames.contains(name.toLowerCase(Locale.ROOT));
    }

    private JsonObject request(String path, JsonObject body) throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path))
            .timeout(Duration.ofSeconds(8))
            .header("X-Plugin-Key", pluginKey)
            .header("Content-Type", "application/json");

        if (body == null) builder.GET();
        else builder.POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8));

        HttpResponse<String> response = http.send(builder.build(),
            HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IOException("HTTP " + response.statusCode());
        }
        return JsonParser.parseString(response.body()).getAsJsonObject();
    }

    private void refreshProtectedNames() {
        try {
            JsonObject response = request("/internal/plugin/protected-staff", null);
            if (!response.has("names") || !response.get("names").isJsonArray()) return;
            Set<String> latest = ConcurrentHashMap.newKeySet();
            latest.addAll(configuredProtectedNames);
            response.getAsJsonArray("names").forEach(value ->
                latest.add(value.getAsString().toLowerCase(Locale.ROOT)));
            protectedNames.clear();
            protectedNames.addAll(latest);
            plugin.getLogger().info("Refreshed protected staff list (" + latest.size() + " names).");
        } catch (Exception ex) {
            plugin.getLogger().warning("Could not refresh protected staff list; retaining last known list.");
        }
    }

    private void report(Player player, String eventType, String details) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            auditStore.record(player.getName(), eventType, details);
            try {
                JsonObject body = new JsonObject();
                body.addProperty("username", player.getName());
                body.addProperty("eventType", eventType);
                body.addProperty("details", details);
                request("/internal/plugin/security-events", body);
            } catch (Exception ex) {
                plugin.getLogger().warning("Could not send staff security event to backend.");
            }
        });
    }

    private boolean authMeRegistered(String name) {
        try {
            Class<?> apiClass = Class.forName("fr.xephi.authme.api.v3.AuthMeApi");
            Object api = apiClass.getMethod("getInstance").invoke(null);
            return Boolean.TRUE.equals(apiClass.getMethod("isRegistered", String.class).invoke(api, name));
        } catch (ReflectiveOperationException ex) {
            plugin.getLogger().severe("Cannot query AuthMe registration state; protected login is denied.");
            return false;
        }
    }

    private boolean authenticated(Player player) {
        try {
            Class<?> apiClass = Class.forName("fr.xephi.authme.api.v3.AuthMeApi");
            Object api = apiClass.getMethod("getInstance").invoke(null);
            return Boolean.TRUE.equals(apiClass.getMethod("isAuthenticated", Player.class).invoke(api, player));
        } catch (ReflectiveOperationException ex) {
            plugin.getLogger().warning("Cannot query AuthMe authentication state.");
            return false;
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (!isProtected(player.getName())) return;

        // Give AuthMe time to finish its premium handshake / automatic login.
        Bukkit.getScheduler().runTaskLater(plugin, () -> verifyProtectedAccount(player), 40L);
    }

    private void verifyProtectedAccount(Player player) {
        if (!player.isOnline() || !isProtected(player.getName())) return;

        if (!authMeRegistered(player.getName())) {
            report(player, "unregistered_attempt",
                "Reserved staff name connected without an existing AuthMe registration.");
            plugin.getLogger().warning("Reserved staff account is not registered in AuthMe: " + player.getName());
            player.kickPlayer("§cTài khoản QTV NIGHTMARE TCYT chưa được đăng ký trong AuthMe.\n"
                + "§7Vui lòng liên hệ Owner để được hỗ trợ.");
            return;
        }

        // AuthMe is the single authority for both password login and Premium Bypass.
        // Never kick or label a player cracked based on a separate plugin's status.
        if (!authenticated(player)) {
            player.sendMessage("§cTài khoản QTV đang chờ AuthMe xác thực. Hãy hoàn tất /login nếu chưa tự động đăng nhập.");
        }
    }

    @EventHandler
    public void onCommand(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (!isProtected(player.getName()) || authenticated(player)) return;

        String raw = event.getMessage().substring(1).trim().toLowerCase(Locale.ROOT);
        String[] parts = raw.split("\\s+", 2);
        String root = parts.length == 0 ? "" : parts[0];
        if (root.startsWith("authme:")) root = root.substring("authme:".length());
        if (root.startsWith("minecraft:")) root = root.substring("minecraft:".length());

        if (Set.of("register", "reg", "unregister", "changepassword", "changepass", "cp").contains(root)) {
            event.setCancelled(true);
            report(player, "blocked_command", "Blocked pre-authentication command: " + root);
            player.sendMessage("§cTên QTV đã được dành riêng. Không thể tự đăng ký hoặc đổi mật khẩu tại đây.");
            return;
        }

        Set<String> allowed = plugin.getConfig().getStringList("protected-staff.allowed-auth-commands")
            .stream().map(name -> name.toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
        if (allowed.isEmpty()) allowed = Set.of("login", "l", "captcha", "2fa");

        if (!allowed.contains(root)) {
            event.setCancelled(true);
            player.sendMessage("§cHãy hoàn tất xác thực AuthMe trước khi sử dụng lệnh.");
        }
    }
}
