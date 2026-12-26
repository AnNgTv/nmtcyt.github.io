package vn.nightmare.tcyt;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class NightmareLink extends JavaPlugin implements Listener {
    private HttpClient http;
    private String baseUrl, pluginKey, adminKey;
    private final Set<String> notifiedRequests = ConcurrentHashMap.newKeySet();

    @Override public void onEnable() {
        saveDefaultConfig();
        baseUrl = getConfig().getString("api-base-url", "").replaceAll("/+$", "");
        pluginKey = getConfig().getString("plugin-key", "");
        adminKey = getConfig().getString("admin-key", "");
        if (!baseUrl.startsWith("https://") || pluginKey.length() < 32 || pluginKey.startsWith("REPLACE_")) {
            getLogger().severe("Configure HTTPS api-base-url and strong plugin-key.");
            getServer().getPluginManager().disablePlugin(this); return;
        }
        if (Bukkit.getPluginManager().getPlugin("AuthMe") == null ||
            Bukkit.getPluginManager().getPlugin("PlayerPoints") == null ||
            Bukkit.getPluginManager().getPlugin("LuckPerms") == null ||
            Bukkit.getPluginManager().getPlugin("Vault") == null) {
            getLogger().severe("AuthMe, PlayerPoints, LuckPerms and Vault must be installed.");
            getServer().getPluginManager().disablePlugin(this); return;
        }
        http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8))
            .followRedirects(HttpClient.Redirect.NEVER).build();
        Bukkit.getPluginManager().registerEvents(this, this);
        Bukkit.getPluginManager().registerEvents(new ProtectedStaffGuard(this), this);
        int syncSeconds = Math.max(30, getConfig().getInt("sync-seconds", 60));
        Bukkit.getScheduler().runTaskTimer(this, this::syncOnlinePlayers, 60L, syncSeconds * 20L);
        int pollSeconds = Math.max(15, getConfig().getInt("command-poll-seconds", 20));
        Bukkit.getScheduler().runTaskTimerAsynchronously(this, this::claimWebsiteCommand, 100L, pollSeconds * 20L);
        Bukkit.getScheduler().runTaskTimerAsynchronously(this, this::pollPendingRequests, 120L, pollSeconds * 20L);
        getLogger().info("Enabled. Snapshot sync and website credit queue are active.");
    }

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) { sender.sendMessage("Use this command in game."); return true; }
        if (args.length == 1 && args[0].equalsIgnoreCase("sync")) {
            if (!authMeLoggedIn(player)) {
                player.sendMessage("§cBạn phải đăng nhập AuthMe thành công trước."); return true;
            }
            player.sendMessage("§7Đang đồng bộ dữ liệu game...");
            syncOnePlayer(player);
            return true;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("duyet")) {
            if (!authMeLoggedIn(player)) {
                player.sendMessage("§cBạn phải đăng nhập AuthMe trước khi duyệt yêu cầu."); return true;
            }
            if (!player.hasPermission("nightmarelink.admin") && !player.hasPermission("nightmarelink.owner")) {
                player.sendMessage("§cBạn không có quyền duyệt yêu cầu."); return true;
            }
            if (adminKey == null || adminKey.length() < 32) {
                player.sendMessage("§cChưa cấu hình admin-key trong NightmareLink/config.yml."); return true;
            }
            String target = args[1];
            if (target.equalsIgnoreCase("list")) {
                listPendingRequests(player);
            } else if (target.matches("[0-9a-fA-F-]{36}")) {
                approveRequest(player, target);
            } else {
                resolveApprovalTarget(player, target);
            }
            return true;
        }
        player.sendMessage("§cDùng: §f/nmtcyt sync §7hoặc §f/nmtcyt duyet <ID|player|số thứ tự|list>");
        return true;
    }

    private void listPendingRequests(Player admin) {
        admin.sendMessage("§eĐang tải danh sách yêu cầu chờ duyệt...");
        Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
            try {
                JsonObject response = get("/internal/commands/pending");
                var requests = response.getAsJsonArray("requests");
                Bukkit.getScheduler().runTask(this, () -> {
                    if (!admin.isOnline()) return;
                    if (requests == null || requests.size() == 0) {
                        admin.sendMessage("§aHiện không có yêu cầu nào đang chờ."); return;
                    }
                    admin.sendMessage("§8[§cNIGHTMARE§8] §eDanh sách yêu cầu chờ duyệt:");
                    int index = 0;
                    for (var element : requests) {
                        if (!element.isJsonObject()) continue;
                        JsonObject item = element.getAsJsonObject();
                        index++;
                        String id = item.get("id").getAsString();
                        String username = item.get("username").getAsString();
                        String type = item.get("type").getAsString();
                        long amount = item.get("amount").getAsLong();
                        admin.sendMessage("§e" + index + ". §f" + username + " §7· §a" + amount + ("points".equalsIgnoreCase(type) ? " xu" : " tiền") + " §8| §7" + id);
                    }
                    admin.sendMessage("§7Duyệt bằng: §f/nmtcyt duyet <số thứ tự|player|ID>");
                });
            } catch (Exception e) {
                send(admin, "§cKhông tải được danh sách yêu cầu: " + e.getMessage());
            }
        });
    }

    private void resolveApprovalTarget(Player admin, String target) {
        admin.sendMessage("§eĐang tìm yêu cầu phù hợp...");
        Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
            try {
                JsonObject response = get("/internal/commands/pending");
                if (!response.has("requests") || !response.get("requests").isJsonArray()) throw new IOException("Backend trả về danh sách không hợp lệ.");
                var requests = response.getAsJsonArray("requests");
                java.util.List<JsonObject> matches = new java.util.ArrayList<>();
                if (target.matches("[0-9]{1,3}")) {
                    int number = Integer.parseInt(target);
                    if (number < 1 || number > requests.size()) throw new IllegalArgumentException("Số thứ tự không tồn tại. Dùng /nmtcyt duyet list để xem danh sách.");
                    JsonObject item = requests.get(number - 1).getAsJsonObject();
                    matches.add(item);
                } else {
                    if (!target.matches("[A-Za-z0-9_]{1,16}")) throw new IllegalArgumentException("Hãy nhập UUID, tên người chơi hoặc số thứ tự.");
                    for (var element : requests) {
                        if (!element.isJsonObject()) continue;
                        JsonObject item = element.getAsJsonObject();
                        if (target.equalsIgnoreCase(item.get("username").getAsString())) matches.add(item);
                    }
                }
                if (matches.isEmpty()) throw new IllegalArgumentException("Không tìm thấy yêu cầu đang chờ của " + target + ".");
                if (matches.size() > 1) {
                    StringBuilder detail = new StringBuilder("Người chơi có nhiều yêu cầu đang chờ. Hãy duyệt bằng ID hoặc số thứ tự:");
                    for (JsonObject item : matches) detail.append("\n").append(item.get("id").getAsString());
                    send(admin, "§e" + detail);
                    return;
                }
                approveRequest(admin, matches.get(0).get("id").getAsString());
            } catch (Exception e) {
                send(admin, "§c" + e.getMessage());
            }
        });
    }

    private void approveRequest(Player admin, String requestId) {
        send(admin, "§eĐang duyệt yêu cầu " + requestId + "...");
        Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
            try {
                JsonObject approval = new JsonObject();
                approval.addProperty("moderator", admin.getName());
                postAdmin("/internal/commands/" + requestId + "/approve", approval);
                send(admin, "§aĐã duyệt yêu cầu " + requestId + ". Server sẽ tự xử lý khi đến lượt.");
            } catch (Exception e) {
                send(admin, "§cDuyệt thất bại: " + e.getMessage());
            }
        });
    }

    private boolean authMeLoggedIn(Player player) {
        try {
            Class<?> cls = Class.forName("fr.xephi.authme.api.v3.AuthMeApi");
            Object api = cls.getMethod("getInstance").invoke(null);
            return api != null && Boolean.TRUE.equals(cls.getMethod("isAuthenticated", Player.class).invoke(api, player));
        } catch (Exception e) { getLogger().fine("AuthMe API check failed: " + e.getClass().getSimpleName()); return false; }
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Bukkit.getScheduler().runTaskLater(this, () -> awaitAuthMeLogin(event.getPlayer(), 0), 40L);
    }

    // AuthMe exposes the player entity before authentication. Do not sync or disclose
    // account-specific notifications until the player has actually logged in.
    private void awaitAuthMeLogin(Player player, int attempts) {
        if (!player.isOnline()) return;
        if (authMeLoggedIn(player)) {
            syncOnePlayer(player);
            deliverQueuedNotifications(player);
            return;
        }
        if (attempts >= 300) {
            getLogger().warning("AuthMe login wait expired for " + player.getName() + "; queued messages remain pending.");
            return;
        }
        Bukkit.getScheduler().runTaskLater(this, () -> awaitAuthMeLogin(player, attempts + 1), 20L);
    }

    private void deliverQueuedNotifications(Player player) {
        Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
            try {
                String username = java.net.URLEncoder.encode(player.getName(), StandardCharsets.UTF_8);
                JsonObject response = get("/internal/commands/notifications?username=" + username);
                if (!response.has("notifications") || !response.get("notifications").isJsonArray()) return;
                java.util.List<String> deliveredIds = new java.util.ArrayList<>();
                java.util.List<String> messages = new java.util.ArrayList<>();
                for (var element : response.getAsJsonArray("notifications")) {
                    if (!element.isJsonObject()) continue;
                    JsonObject item = element.getAsJsonObject();
                    String id = item.get("id").getAsString();
                    String status = item.get("status").getAsString();
                    String message = item.has("message") && !item.get("message").isJsonNull()
                        ? item.get("message").getAsString() : "Yêu cầu đã được xử lý.";
                    messages.add(("completed".equalsIgnoreCase(status) ? "§a[Thành công] " : "§c[Thất bại] ") + message + " §7(Mã: " + id + ")");
                    deliveredIds.add(id);
                }
                if (deliveredIds.isEmpty()) return;
                Bukkit.getScheduler().runTask(this, () -> {
                    if (!player.isOnline()) return;
                    for (String message : messages) player.sendMessage("§8[§cNIGHTMARE§8] " + message);
                    Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
                        try {
                            JsonObject ack = new JsonObject();
                            com.google.gson.JsonArray ids = new com.google.gson.JsonArray();
                            for (String id : deliveredIds) ids.add(id);
                            ack.add("ids", ids);
                            post("/internal/commands/notifications/ack", ack);
                        } catch (Exception e) {
                            getLogger().warning("Could not acknowledge player notifications: " + e.getClass().getSimpleName());
                        }
                    });
                });
            } catch (Exception e) {
                getLogger().warning("Queued player notification fetch failed: " + e.getClass().getSimpleName());
            }
        });
    }

    // Snapshot is read from the live server APIs, never parsed from chat/RCON output.
    private void syncOnlinePlayers() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            try {
                UUID uuid = player.getUniqueId();
                String rank = readLuckPermsPrimaryGroup(uuid);
                Number points = readPlayerPoints(uuid);
                Number balance = readVaultBalance(player);
                if (rank == null || points == null || balance == null) {
                    getLogger().fine("Skipping incomplete snapshot for " + player.getName());
                    continue;
                }
                JsonObject body = new JsonObject();
                body.addProperty("uuid", uuid.toString());
                body.addProperty("username", player.getName());
                body.addProperty("rank", rank);
                body.addProperty("points", new java.math.BigDecimal(points.toString()).toBigIntegerExact().toString());
                body.addProperty("balance", balance.doubleValue());
                Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
                    try { post("/internal/sync/player", body); }
                    catch (Exception e) { getLogger().warning("Player sync failed for " + player.getName() + ": " + safeError(e)); }
                });
            } catch (Exception e) {
                getLogger().warning("Could not read game data for " + player.getName() + ": " + e.getClass().getSimpleName());
            }
        }
    }

    private String readLuckPermsPrimaryGroup(UUID uuid) throws Exception {
        Class<?> provider = Class.forName("net.luckperms.api.LuckPermsProvider");
        Object luckPerms = provider.getMethod("get").invoke(null);
        Object userManager = luckPerms.getClass().getMethod("getUserManager").invoke(luckPerms);
        Object user = userManager.getClass().getMethod("getUser", UUID.class).invoke(userManager, uuid);
        if (user == null) return null; // Wait for LuckPerms cache; never guess a rank.
        Object group = Class.forName("net.luckperms.api.model.user.User").getMethod("getPrimaryGroup").invoke(user);
        return group instanceof String ? (String) group : null;
    }

    private Number readPlayerPoints(UUID uuid) throws Exception {
        org.bukkit.plugin.Plugin plugin = Bukkit.getPluginManager().getPlugin("PlayerPoints");
        if (plugin == null || !plugin.isEnabled()) return null;
        Object api = plugin.getClass().getMethod("getAPI").invoke(plugin);
        Object value = api.getClass().getMethod("look", UUID.class).invoke(api, uuid);
        return value instanceof Number ? (Number) value : null;
    }

    private Number readVaultBalance(Player player) throws Exception {
        Class<?> economyClass = Class.forName("net.milkbowl.vault.economy.Economy");
        Object registration = Bukkit.getServicesManager().getRegistration(economyClass);
        if (registration == null) return null;
        Object economy = registration.getClass().getMethod("getProvider").invoke(registration);
        Object value = economyClass.getMethod("getBalance", org.bukkit.OfflinePlayer.class).invoke(economy, player);
        return value instanceof Number ? (Number) value : null;
    }

    private void syncOnePlayer(Player player) {
        try {
            UUID uuid = player.getUniqueId();
            String rank = readLuckPermsPrimaryGroup(uuid);
            Number points = readPlayerPoints(uuid);
            Number balance = readVaultBalance(player);
            if (rank == null || points == null || balance == null) {
                player.sendMessage("§cChưa đọc đủ dữ liệu LuckPerms/PlayerPoints/Vault."); return;
            }
            JsonObject body = new JsonObject();
            body.addProperty("uuid", uuid.toString());
            body.addProperty("username", player.getName());
            body.addProperty("rank", rank);
            body.addProperty("points", new java.math.BigDecimal(points.toString()).toBigIntegerExact().toString());
            body.addProperty("balance", balance.doubleValue());
            Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
                try { post("/internal/sync/player", body); send(player, "§aĐã đồng bộ hồ sơ lên website."); }
                catch (Exception e) { getLogger().warning("Manual player sync failed for " + player.getName() + ": " + safeError(e)); send(player, "§cĐồng bộ thất bại. Chi tiết đã được ghi vào Console."); }
            });
        } catch (Exception e) { player.sendMessage("§cKhông đọc được dữ liệu game. Kiểm tra plugin phụ thuộc."); }
    }

    private JsonObject post(String path, JsonObject body) throws IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + path))
            .timeout(Duration.ofSeconds(12)).header("Content-Type", "application/json")
            .header("X-Plugin-Key", pluginKey)
            .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8)).build();
        HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (res.statusCode() < 200 || res.statusCode() >= 300) throw new IOException("HTTP " + res.statusCode() + ": " + responseDetail(res.body()));
        return JsonParser.parseString(res.body()).getAsJsonObject();
    }

    private JsonObject get(String path) throws IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + path))
            .timeout(Duration.ofSeconds(12)).header("X-Plugin-Key", pluginKey).GET().build();
        HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (res.statusCode() < 200 || res.statusCode() >= 300) throw new IOException("HTTP " + res.statusCode() + ": " + responseDetail(res.body()));
        return JsonParser.parseString(res.body()).getAsJsonObject();
    }

    private JsonObject postAdmin(String path, JsonObject body) throws IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + path))
            .timeout(Duration.ofSeconds(12)).header("Content-Type", "application/json")
            .header("X-Admin-Key", adminKey)
            .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8)).build();
        HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (res.statusCode() < 200 || res.statusCode() >= 300) {
            String detail = "HTTP " + res.statusCode();
            try { detail = JsonParser.parseString(res.body()).getAsJsonObject().get("message").getAsString(); }
            catch (Exception ignored) { }
            throw new IOException(detail);
        }
        return JsonParser.parseString(res.body()).getAsJsonObject();
    }

    // Notify online admins/owners once per pending request while this plugin session is running.
    private void pollPendingRequests() {
        try {
            JsonObject response = get("/internal/commands/pending");
            if (!response.has("requests") || !response.get("requests").isJsonArray()) return;
            for (var element : response.getAsJsonArray("requests")) {
                if (!element.isJsonObject()) continue;
                JsonObject request = element.getAsJsonObject();
                String id = request.get("id").getAsString();
                String username = request.get("username").getAsString();
                String type = request.get("type").getAsString();
                long amount = request.get("amount").getAsLong();
                Bukkit.getScheduler().runTask(this, () -> {
                    java.util.List<? extends Player> admins = Bukkit.getOnlinePlayers().stream()
                        .filter(p -> p.hasPermission("nightmarelink.admin") || p.hasPermission("nightmarelink.owner"))
                        .toList();
                    if (admins.isEmpty() || !notifiedRequests.add(id)) return;
                    String label = "points".equalsIgnoreCase(type) ? "xu" : "tiền";
                    String msg = "§8[§cNIGHTMARE§8] §eYêu cầu mới §7| §f" + username + " §7muốn nhận §a" + amount + " " + label
                        + "§7.\n§7Mã: §f" + id + "\n§aDuyệt: §f/nmtcyt duyet " + id;
                    for (Player admin : admins) admin.sendMessage(msg);
                });
            }
        } catch (Exception e) {
            getLogger().warning("Pending request notification poll failed: " + e.getClass().getSimpleName());
        }
    }

    // Claim is durable on the backend before any balance mutation. A command left in
    // processing after a crash is deliberately not replayed automatically.
    private void claimWebsiteCommand() {
        try {
            JsonObject response = post("/internal/commands/claim", new JsonObject());
            if (!response.has("command") || response.get("command").isJsonNull()) return;
            JsonObject command = response.getAsJsonObject("command");
            Bukkit.getScheduler().runTask(this, () -> processWebsiteCommand(command));
        } catch (Exception e) {
            getLogger().warning("Website command poll failed: " + e.getClass().getSimpleName());
        }
    }

    private void processWebsiteCommand(JsonObject command) {
        String id = command.get("id").getAsString();
        String username = command.get("username").getAsString();
        String type = command.get("type").getAsString();
        long amount = command.get("amount").getAsLong();
        boolean success = false;
        String message;
        try {
            if (amount < 1 || amount > 1_000_000L) throw new IllegalArgumentException("Số lượng vượt giới hạn.");
            org.bukkit.OfflinePlayer target = Bukkit.getOfflinePlayer(username);
            if ("points".equals(type)) {
                org.bukkit.plugin.Plugin pointsPlugin = Bukkit.getPluginManager().getPlugin("PlayerPoints");
                if (pointsPlugin == null || !pointsPlugin.isEnabled()) throw new IllegalStateException("PlayerPoints chưa hoạt động.");
                Object api = pointsPlugin.getClass().getMethod("getAPI").invoke(pointsPlugin);
                Object result = api.getClass().getMethod("give", UUID.class, int.class)
                    .invoke(api, target.getUniqueId(), (int) amount);
                if (result instanceof Boolean && !((Boolean) result)) throw new IllegalStateException("PlayerPoints từ chối cộng xu.");
            } else if ("money".equals(type)) {
                Class<?> economyClass = Class.forName("net.milkbowl.vault.economy.Economy");
                Object registration = Bukkit.getServicesManager().getRegistration(economyClass);
                if (registration == null) throw new IllegalStateException("Không tìm thấy Vault Economy.");
                Object economy = registration.getClass().getMethod("getProvider").invoke(registration);
                Object result = economyClass.getMethod("depositPlayer", org.bukkit.OfflinePlayer.class, double.class)
                    .invoke(economy, target, (double) amount);
                Object ok = result.getClass().getMethod("transactionSuccess").invoke(result);
                if (!Boolean.TRUE.equals(ok)) throw new IllegalStateException("Vault từ chối cộng tiền.");
            } else throw new IllegalArgumentException("Loại giao dịch không hợp lệ.");
            success = true;
            message = "Đã cộng " + amount + ("points".equals(type) ? " xu" : " tiền") + " cho " + username + ".";
        } catch (Exception e) {
            message = e.getCause() != null && e.getCause().getMessage() != null
                ? e.getCause().getMessage() : (e.getMessage() == null ? "Không xử lý được giao dịch." : e.getMessage());
            getLogger().warning("Website command " + id + " failed: " + e.getClass().getSimpleName());
        }
        final boolean completed = success;
        final String resultMessage = message;
        Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
            try {
                JsonObject ack = new JsonObject();
                ack.addProperty("success", completed);
                ack.addProperty("message", resultMessage);
                post("/internal/commands/" + id + "/complete", ack);
                Bukkit.getScheduler().runTask(this, () -> {
                    Player recipient = Bukkit.getPlayerExact(username);
                    if (recipient == null || !recipient.isOnline() || !authMeLoggedIn(recipient)) return;
                    recipient.sendMessage("§8[§cNIGHTMARE§8] " + (completed ? "§a" : "§c") + resultMessage + " §7(Mã: " + id + ")");
                    Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
                        try {
                            JsonObject notificationAck = new JsonObject();
                            com.google.gson.JsonArray ids = new com.google.gson.JsonArray();
                            ids.add(id);
                            notificationAck.add("ids", ids);
                            post("/internal/commands/notifications/ack", notificationAck);
                        } catch (Exception notifyError) {
                            getLogger().warning("Could not acknowledge online player notification: " + notifyError.getClass().getSimpleName());
                        }
                    });
                });
            } catch (Exception e) {
                getLogger().severe("Could not acknowledge website command " + id + ". It remains processing for manual review.");
            }
        });
    }

    private String safeError(Exception e) {
        String message = e.getMessage();
        if (message == null || message.isBlank()) message = e.getClass().getSimpleName();
        return message.replaceAll("[\\r\\n]+", " ").substring(0, Math.min(message.length(), 500));
    }

    private String responseDetail(String body) {
        if (body == null || body.isBlank()) return "empty response";
        return body.replaceAll("[\\r\\n]+", " ").substring(0, Math.min(body.length(), 500));
    }

    private void send(Player player, String msg) {
        Bukkit.getScheduler().runTask(this, () -> { if (player.isOnline()) player.sendMessage(msg); });
    }

  }
            
