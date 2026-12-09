package vn.nightmare.tcyt;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;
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
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Protects reserved staff names on offline-mode servers.
 * FastLogin performs the actual Mojang session ownership verification;
 * AuthMe remains the password/authentication authority for registered accounts.
 */
public final class ProtectedStaffGuard implements Listener {
    private static final int MAX_STATUS_RETRIES = 15;

    private final JavaPlugin plugin;
    private final Set<String> protectedNames = ConcurrentHashMap.newKeySet();
    private final HttpClient http = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(5))
        .followRedirects(HttpClient.Redirect.NEVER)
        .build();

    private final String baseUrl;
    private final String pluginKey;

    public ProtectedStaffGuard(JavaPlugin plugin) {
        this.plugin = plugin;
        this.baseUrl = plugin.getConfig().getString("api-base-url", "").replaceAll("/+$", "");
        this.pluginKey = plugin.getConfig().getString("plugin-key", "");
        protectedNames.addAll(plugin.getConfig().getStringList("protected-staff.names").stream()
            .map(name -> name.toLowerCase(Locale.ROOT))
            .collect(Collectors.toSet()));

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

        if (body == null) {
            builder.GET();
        } else {
            builder.POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8));
        }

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
            plugin.getLogger().severe("Cannot query AuthMe registration state; protected login will fail closed.");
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

    /**
     * FastLogin's Bukkit API exposes PREMIUM / CRACKED / UNKNOWN for the
     * current online UUID. Reflection keeps FastLogin an optional compile-time
     * dependency while still requiring it at runtime for protected staff.
     */
    private String fastLoginStatus(Player player) throws ReflectiveOperationException {
        Plugin fastLogin = Bukkit.getPluginManager().getPlugin("FastLogin");
        if (fastLogin == null || !fastLogin.isEnabled()) return "MISSING";

        Object status = fastLogin.getClass()
            .getMethod("getStatus", UUID.class)
            .invoke(fastLogin, player.getUniqueId());

        return status == null ? "UNKNOWN" : status.toString().toUpperCase(Locale.ROOT);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (!isProtected(player.getName())) return;

        // FastLogin documents that proxy status can arrive 1-2 seconds after join.
        Bukkit.getScheduler().runTaskLater(plugin, () -> verifyProtectedAccount(player, 0), 40L);
    }

    private void verifyProtectedAccount(Player player, int attempt) {
        if (!player.isOnline() || !isProtected(player.getName())) return;

        boolean requirePremium = plugin.getConfig().getBoolean("protected-staff.require-premium-auth", true);
        if (requirePremium) {
            final String status;
            try {
                status = fastLoginStatus(player);
            } catch (ReflectiveOperationException ex) {
                plugin.getLogger().warning("FastLogin status API unavailable for " + player.getName()
                    + "; falling back to AuthMe password authentication instead of disconnecting.");
                continueWithAuthMe(player);
                return;
            }

            if ("MISSING".equals(status)) {
                plugin.getLogger().warning("FastLogin is missing/disabled; protected account "
                    + player.getName() + " will require AuthMe password authentication.");
                continueWithAuthMe(player);
                return;
            }

            if ("UNKNOWN".equals(status)) {
                if (attempt < MAX_STATUS_RETRIES) {
                    Bukkit.getScheduler().runTaskLater(plugin,
                        () -> verifyProtectedAccount(player, attempt + 1), 20L);
                    return;
                }
                plugin.getLogger().warning("FastLogin status stayed UNKNOWN for " + player.getName()
                    + "; falling back to AuthMe password authentication. No automatic kick.");
                continueWithAuthMe(player);
                return;
            }

            if ("CRACKED".equals(status)) {
                reject(player, "premium_verification_failed",
                    "Reserved staff name connected with FastLogin status=CRACKED.");
                return;
            }

            if (!"PREMIUM".equals(status)) {
                plugin.getLogger().warning("Unexpected FastLogin status '" + status + "' for "
                    + player.getName() + "; falling back to AuthMe password authentication.");
                continueWithAuthMe(player);
                return;
            }
        }

        continueWithAuthMe(player);
    }

    private void continueWithAuthMe(Player player) {
        if (!player.isOnline()) return;
        if (!authMeRegistered(player.getName())) {
            reject(player, "unregistered_attempt",
                "Reserved staff name has no existing AuthMe registration.");
            return;
        }

        if (!authenticated(player)) {
            player.sendMessage("§cTài khoản QTV đã được bảo vệ. Hãy đăng nhập AuthMe bằng mật khẩu riêng.");
        }
    }

    private void reject(Player player, String eventType, String details) {
        report(player, eventType, details);
        plugin.getLogger().warning("Denied protected staff login for " + player.getName() + ": " + eventType);
        player.kickPlayer("§cTài khoản QTV NIGHTMARE TCYT yêu cầu xác thực Java Premium chính chủ.\n"
            + "§7Nếu bạn là chủ tài khoản, hãy kiểm tra launcher và liên hệ Owner.");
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
            player.sendMessage("§cHãy đăng nhập AuthMe trước khi sử dụng lệnh.");
        }
    }
}
