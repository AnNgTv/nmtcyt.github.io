package vn.nightmare.tcyt;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Protects reserved staff names on offline-mode servers.
 * AuthMe remains the only password store and authentication authority.
 */
public final class ProtectedStaffGuard implements Listener {
    private final JavaPlugin plugin;
    private final Set<String> protectedNames;

    public ProtectedStaffGuard(JavaPlugin plugin) {
        this.plugin = plugin;
        this.protectedNames = plugin.getConfig().getStringList("protected-staff.names")
            .stream().map(s -> s.toLowerCase(Locale.ROOT)).collect(Collectors.toUnmodifiableSet());
    }

    private boolean isProtected(String name) {
        return protectedNames.contains(name.toLowerCase(Locale.ROOT));
    }

    private boolean authMeRegistered(String name) {
        try {
            Class<?> apiClass = Class.forName("fr.xephi.authme.api.v3.AuthMeApi");
            Object api = apiClass.getMethod("getInstance").invoke(null);
            Method method = apiClass.getMethod("isRegistered", String.class);
            return Boolean.TRUE.equals(method.invoke(api, name));
        } catch (ReflectiveOperationException ex) {
            plugin.getLogger().severe("Cannot query AuthMe registration state; protected login will fail closed.");
            return false;
        }
    }

    private boolean authenticated(Player player) {
        try {
            Class<?> apiClass = Class.forName("fr.xephi.authme.api.v3.AuthMeApi");
            Object api = apiClass.getMethod("getInstance").invoke(null);
            Method method = apiClass.getMethod("isAuthenticated", Player.class);
            return Boolean.TRUE.equals(method.invoke(api, player));
        } catch (ReflectiveOperationException ex) {
            plugin.getLogger().warning("Cannot query AuthMe authentication state.");
            return false;
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (!isProtected(player.getName())) return;

        // Let AuthMe initialize its player session before querying its API.
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) return;
            if (!authMeRegistered(player.getName())) {
                player.kickPlayer("§cTên tài khoản này được NIGHTMARE TCYT dành riêng cho QTV.\n§7Hãy liên hệ Owner để được cấp quyền đăng nhập.");
                plugin.getLogger().warning("Blocked unregistered login attempt for protected staff name: " + player.getName());
                return;
            }
            if (!authenticated(player)) {
                player.sendMessage("§cTài khoản QTV được bảo vệ. Hãy đăng nhập bằng mật khẩu AuthMe của riêng bạn.");
            }
        }, 2L);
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

        // Never allow a protected staff name to self-register or alter its password
        // through alternate AuthMe command aliases before authentication.
        if (Set.of("register", "reg", "unregister", "changepassword", "changepass", "cp").contains(root)) {
            event.setCancelled(true);
            player.sendMessage("§cTên QTV đã được dành riêng. Không thể tự đăng ký hoặc đổi mật khẩu tại đây.");
            return;
        }

        Set<String> allowed = plugin.getConfig().getStringList("protected-staff.allowed-auth-commands")
            .stream().map(s -> s.toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
        if (allowed.isEmpty()) allowed = Set.of("login", "l", "captcha", "2fa");
        if (!allowed.contains(root)) {
            event.setCancelled(true);
            player.sendMessage("§cHãy đăng nhập AuthMe trước khi sử dụng lệnh.");
        }
    }
}
