package vn.nightmare.origin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.UUID;

public final class NightmareOrigin extends JavaPlugin implements Listener, TabExecutor {
    private NamespacedKey actionKey;

    private static final class OriginHolder implements InventoryHolder {
        private Inventory inventory;
        @Override public Inventory getInventory() { return inventory; }
    }

    private Inventory createMenu(String title) {
        OriginHolder holder = new OriginHolder();
        holder.inventory = Bukkit.createInventory(holder, 54, color(title));
        return holder.inventory;
    }

    @Override public void onEnable() {
        saveDefaultConfig();
        actionKey = new NamespacedKey(this, "origin_action");
        Bukkit.getPluginManager().registerEvents(this, this);
        if (getCommand("origin") != null) getCommand("origin").setExecutor(this);
        getLogger().info("NIGHTMARE ORIGIN SYSTEM 0.1.0 enabled.");
    }

    @Override public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return args.length == 1 ? List.of("reload") : List.of();
    }

    private boolean isOwner(Player player) {
        String raw = getConfig().getString("owner-uuid", "").trim();
        if (raw.isEmpty()) return false;
        try { return player.getUniqueId().equals(UUID.fromString(raw)); }
        catch (IllegalArgumentException ex) {
            getLogger().warning("Invalid owner-uuid in config.yml.");
            return false;
        }
    }

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            if (!(sender instanceof Player p) || !isOwner(p)) {
                sender.sendMessage(Component.text("Owner UUID required.", NamedTextColor.RED));
                return true;
            }
            reloadConfig();
            sender.sendMessage(color("<#D4AF37>Origin System configuration reloaded."));
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command must be used in-game.");
            return true;
        }
        if (!isOwner(player)) {
            player.sendMessage(color(getConfig().getString("messages.denied", "<red>Access denied.")));
            return true;
        }
        player.sendMessage(color(getConfig().getString("messages.welcome", "<gold>DUONGZX")));
        openMain(player);
        return true;
    }

    private void openMain(Player player) {
        String title = getConfig().getString("appearance.title", "<dark_red>NIGHTMARE <light_purple>ORIGIN SYSTEM");
        Inventory inv = createMenu(title);
        fill(inv);
        add(inv, 10, Material.END_PORTAL, "<#B266FF><bold>WORLD</bold>", "worlds", "Quản lý các giới và chiều không gian.");
        add(inv, 12, Material.NETHER_STAR, "<#FF5555><bold>SEVEN SINS</bold>", "sins", "Thất Đại Tội và bảy thực thể đại diện.");
        add(inv, 14, Material.MAP, "<#D4AF37><bold>TERRITORY</bold>", "territory", "Lãnh thổ và khu vực sở hữu.");
        add(inv, 16, Material.CHEST, "<#D4AF37><bold>PROPERTY</bold>", "property", "Tài sản, công trình và vật phẩm.");
        add(inv, 20, Material.GOLD_INGOT, "<#D4AF37><bold>TREASURY</bold>", "treasury", "Ngân khố và tài nguyên.");
        add(inv, 22, Material.WRITABLE_BOOK, "<#B266FF><bold>ORGANIZATION</bold>", "organization", "Tổ chức, phe phái và thành viên.");
        add(inv, 24, Material.VILLAGER_SPAWN_EGG, "<#B266FF><bold>CIVILIZATION</bold>", "civilization", "Nền văn minh và cộng đồng.");
        add(inv, 28, Material.ENDER_EYE, "<#FF5555><bold>ENTITY</bold>", "entity", "Thực thể, NPC và sinh vật đặc biệt.");
        add(inv, 30, Material.AMETHYST_SHARD, "<#B266FF><bold>CREATION</bold>", "creation", "Không gian sáng tạo nội dung.");
        add(inv, 32, Material.NETHERITE_BLOCK, "<#D4AF37><bold>AUTHORITY</bold>", "authority", "Thiết lập quyền sở hữu tối cao.");
        add(inv, 34, Material.REPEATER, "<#AAAAAA><bold>SYSTEM</bold>", "system", "Cấu hình và trạng thái hệ thống.");
        add(inv, 49, Material.BOOK, "<#D4AF37>ARCHIVE", "archive", "Nhật ký và kho lưu trữ.");
        player.openInventory(inv);
    }

    private void openPage(Player player, String page) {
        Inventory inv = createMenu("<#8B0000>NIGHTMARE <#B266FF>» " + page.toUpperCase());
        fill(inv);
        if (page.equals("worlds")) {
            String[] names = {"Thiên Giới", "Thần Giới", "Tiên Giới", "Ma Giới", "Yêu Giới", "Nhân Giới", "Minh Giới", "Long Giới", "Hư Vô Giới"};
            Material[] icons = {Material.QUARTZ_BLOCK, Material.NETHER_STAR, Material.AMETHYST_BLOCK, Material.NETHER_BRICK, Material.SPAWNER, Material.GRASS_BLOCK, Material.SOUL_SAND, Material.DRAGON_EGG, Material.END_PORTAL_FRAME};
            for (int i=0;i<names.length;i++) add(inv, 10+i, icons[i], "<#B266FF>" + names[i], "view:" + names[i], "Khu vực thuộc Origin System.");
        } else if (page.equals("sins")) {
            String[] names = {"Ngạo Mạn", "Tham Lam", "Dục Vọng", "Đố Kỵ", "Phàm Ăn", "Phẫn Nộ", "Lười Biếng"};
            Material[] icons = {Material.GOLDEN_HELMET, Material.GOLD_INGOT, Material.ROSE_BUSH, Material.ENDER_EYE, Material.CAKE, Material.BLAZE_POWDER, Material.CLOCK};
            for (int i=0;i<names.length;i++) add(inv, 10+i, icons[i], "<#FF5555>" + names[i], "view:" + names[i], "Một nhánh của Thất Đại Tội.");
        } else {
            add(inv, 22, Material.BARRIER, "<#FF5555>Chưa triển khai", "noop", "Phân hệ này sẽ được mở rộng ở các bản tiếp theo.");
        }
        add(inv, 49, Material.ARROW, "<#D4AF37>Quay lại", "back", "Trở về bảng điều khiển.");
        player.openInventory(inv);
    }

    private void fill(Inventory inv) {
        ItemStack pane = item(Material.BLACK_STAINED_GLASS_PANE, color("<#8B0000> "));
        for (int i=0;i<inv.getSize();i++) if (i<9 || i>=45 || i%9==0 || i%9==8) inv.setItem(i, pane);
    }

    private void add(Inventory inv, int slot, Material material, String name, String action, String lore) {
        ItemStack stack = item(material, color(name));
        ItemMeta meta = stack.getItemMeta();
        meta.lore(List.of(color("<#AAAAAA>" + lore)));
        meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, action);
        stack.setItemMeta(meta);
        inv.setItem(slot, stack);
    }

    private ItemStack item(Material material, Component name) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(name);
        stack.setItemMeta(meta);
        return stack;
    }

    @EventHandler public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof OriginHolder) event.setCancelled(true);
    }

    @EventHandler public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof OriginHolder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!isOwner(player)) { player.closeInventory(); return; }
        if (event.getClickedInventory() != event.getView().getTopInventory()) return;
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta()) return;
        String action = clicked.getItemMeta().getPersistentDataContainer().get(actionKey, PersistentDataType.STRING);
        if (action == null) return;
        if (action.equals("back")) openMain(player);
        else if (List.of("worlds","sins").contains(action)) openPage(player, action);
        else if (action.startsWith("view:")) player.sendMessage(color("<#D4AF37>Đã chọn: <#B266FF>" + action.substring(5) + " <#AAAAAA>· Dữ liệu chi tiết sẽ được bổ sung."));
    }

    private Component color(String input) {
        if (input == null) return Component.empty();
        String s = input.replace('&', '§');
        Component result = Component.empty();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("<#([A-Fa-f0-9]{6})>").matcher(s);
        int last = 0;
        while (m.find()) {
            if (m.start() > last) result = result.append(Component.text(s.substring(last, m.start())));
            TextColor c = TextColor.fromHexString("#" + m.group(1));
            result = result.append(Component.text("", c));
            last = m.end();
        }
        if (last < s.length()) result = result.append(Component.text(s.substring(last)));
        // MiniMessage handles named colors, gradients and formatting tags safely for our configured strings.
        return net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().deserialize(s);
    }
}