package me.tarun.hearts;

import java.util.*;
import java.util.function.BiConsumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

public class Emotes implements Listener, CommandExecutor {
    private static class Menu implements InventoryHolder {
        Inventory inv;
        @Override public Inventory getInventory() { return inv; }
    }
    private record Emote(String name, Material icon, BiConsumer<Player, Integer> frame) {}

    private final JavaPlugin plugin;
    private final NamespacedKey key;
    private final Map<UUID, Long> cooldown = new HashMap<>();
    private final List<Emote> emotes = List.of(
        new Emote("Thunder God", Material.LIGHTNING_ROD, (p, t) -> {
            ring(p, Particle.ELECTRIC_SPARK, 1.2, t * 0.1, t * 0.4);
            if (t % 15 == 0) p.getWorld().strikeLightningEffect(p.getLocation()); // sirf dikhawa, damage nahi
        }),
        new Emote("Ground Smash", Material.COARSE_DIRT, (p, t) -> {
            Location l = p.getLocation();
            var ground = l.clone().subtract(0, 1, 0).getBlock().getBlockData();
            if (ground.getMaterial().isAir()) ground = Material.STONE.createBlockData();
            double r = (t % 20) * 0.25;
            for (int i = 0; i < 24; i++) {
                double a = i * Math.PI / 12;
                p.getWorld().spawnParticle(Particle.BLOCK, l.clone().add(Math.cos(a) * r, 0.2, Math.sin(a) * r), 4, ground);
            }
            if (t % 20 == 0) p.getWorld().playSound(l, Sound.ENTITY_GENERIC_EXPLODE, 0.6f, 0.7f);
        }),
        new Emote("Magic Portal", Material.BLAZE_POWDER, (p, t) -> {
            var dir = p.getLocation().getDirection().setY(0).normalize();
            Location c = p.getLocation().add(dir.clone().multiply(1.8)).add(0, 1.2, 0);
            for (int i = 0; i < 12; i++) {
                double a = i * Math.PI / 6 + t * 0.25;
                Location at = c.clone().add(-dir.getZ() * Math.cos(a) * 1.1, Math.sin(a) * 1.1, dir.getX() * Math.cos(a) * 1.1);
                p.getWorld().spawnParticle(Particle.FLAME, at, 1, 0, 0, 0, 0);
            }
        }),
        new Emote("Power Aura", Material.END_ROD, (p, t) -> {
            for (int k = 0; k < 3; k++)
                ring(p, Particle.END_ROD, 0.9, (t % 30) * 0.08, t * 0.3 + k * 2.1);
        }),
        new Emote("Frost Storm", Material.SNOWBALL, (p, t) -> {
            for (int k = 0; k < 8; k++)
                ring(p, Particle.SNOWFLAKE, 0.4 + k * 0.2, k * 0.3, t * 0.35 + k);
        }),
        new Emote("Soul Fire", Material.SOUL_LANTERN, (p, t) -> {
            for (int k = 0; k < 6; k++)
                ring(p, Particle.SOUL_FIRE_FLAME, 1.5, (t % 20) * 0.1, k * Math.PI / 3 + t * 0.15);
        })
    );

    public Emotes(JavaPlugin plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "emote_item");
    }

    private static void ring(Player p, Particle particle, double radius, double height, double angle) {
        for (int i = 0; i < 2; i++) {
            double a = angle + i * Math.PI;
            p.getWorld().spawnParticle(particle,
                p.getLocation().add(Math.cos(a) * radius, height, Math.sin(a) * radius), 1, 0, 0, 0, 0);
        }
    }

    private static Component text(String s) { return Component.text(s, NamedTextColor.GOLD); }

    private void open(Player p) {
        Menu menu = new Menu();
        menu.inv = Bukkit.createInventory(menu, 9, text("Emotes"));
        for (int i = 0; i < emotes.size(); i++) {
            ItemStack item = new ItemStack(emotes.get(i).icon());
            ItemMeta meta = item.getItemMeta();
            meta.displayName(text(emotes.get(i).name()));
            item.setItemMeta(meta);
            menu.inv.setItem(i, item);
        }
        p.openInventory(menu.inv);
    }

    private void play(Player p, Emote emote) {
        long now = System.currentTimeMillis();
        if (now < cooldown.getOrDefault(p.getUniqueId(), 0L)) return;
        cooldown.put(p.getUniqueId(), now + 4000);
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.4f);
        new BukkitRunnable() {
            int t = 0;
            @Override public void run() {
                if (!p.isOnline() || p.isDead() || t >= 60) { cancel(); return; }
                emote.frame().accept(p, t++);
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    private boolean isButton(ItemStack item) {
        return item != null && item.hasItemMeta() && item.getItemMeta().getPersistentDataContainer().has(key);
    }

    private void giveButton(Player p) {
        for (ItemStack item : p.getInventory().getContents()) if (isButton(item)) return;
        ItemStack star = new ItemStack(Material.NETHER_STAR);
        ItemMeta meta = star.getItemMeta();
        meta.displayName(text("Emote Menu"));
        meta.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        star.setItemMeta(meta);
        if (p.getInventory().getItem(8) == null) p.getInventory().setItem(8, star);
        else p.getInventory().addItem(star);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (sender instanceof Player p) { giveButton(p); open(p); }
        return true;
    }

    @EventHandler public void onJoin(PlayerJoinEvent e) { giveButton(e.getPlayer()); }
    @EventHandler public void onRespawn(PlayerRespawnEvent e) {
        plugin.getServer().getScheduler().runTask(plugin, () -> giveButton(e.getPlayer()));
    }
    @EventHandler public void onDeath(PlayerDeathEvent e) { e.getDrops().removeIf(this::isButton); }
    @EventHandler public void onDrop(PlayerDropItemEvent e) {
        if (isButton(e.getItemDrop().getItemStack())) e.setCancelled(true);
    }

    // Java: Shift + F
    @EventHandler public void onSwap(PlayerSwapHandItemsEvent e) {
        if (e.getPlayer().isSneaking()) { e.setCancelled(true); open(e.getPlayer()); }
    }

    // Java + Bedrock: Nether Star use karo
    @EventHandler public void onUse(PlayerInteractEvent e) {
        if (e.getAction() == Action.PHYSICAL || !isButton(e.getItem())) return;
        if (e.getAction() == Action.LEFT_CLICK_AIR || e.getAction() == Action.LEFT_CLICK_BLOCK) return;
        e.setCancelled(true);
        open(e.getPlayer());
    }

    @EventHandler public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Menu)) return;
        e.setCancelled(true);
        int slot = e.getRawSlot();
        if (slot < 0 || slot >= emotes.size() || !(e.getWhoClicked() instanceof Player p)) return;
        plugin.getServer().getScheduler().runTask(plugin, () -> { p.closeInventory(); play(p, emotes.get(slot)); });
    }

    @EventHandler public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Menu) e.setCancelled(true);
    }
}
