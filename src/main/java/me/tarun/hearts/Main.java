package me.tarun.hearts;

import java.util.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.ItemMergeEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scoreboard.*;

public class Main extends JavaPlugin implements Listener {
    private final Map<UUID, Item[]> shown = new HashMap<>();
    private final Set<UUID> usingOwnInventory = new HashSet<>();
    private NamespacedKey key;
    private Objective health;

    @Override
    public void onEnable() {
        key = new NamespacedKey(this, "hp");
        Scoreboard board = Bukkit.getScoreboardManager().getMainScoreboard();
        Objective old = board.getObjective("hp_below");
        if (old != null) old.unregister();
        health = board.registerNewObjective("hp_below", Criteria.DUMMY,
                Component.text("\u2764", NamedTextColor.RED));
        health.setDisplaySlot(DisplaySlot.BELOW_NAME);
        getServer().getPluginManager().registerEvents(this, this);
        Emotes emotes = new Emotes(this);
        getServer().getPluginManager().registerEvents(emotes, this);
        getCommand("emote").setExecutor(emotes);
        getServer().getScheduler().runTaskTimer(this, this::tick, 20L, 2L);
    }

    @Override
    public void onDisable() {
        new ArrayList<>(shown.keySet()).forEach(this::clear);
        if (health != null) health.unregister();
        for (World w : Bukkit.getWorlds())
            for (LivingEntity e : w.getLivingEntities())
                if (e.getPersistentDataContainer().has(key)) {
                    e.customName(null);
                    e.setCustomNameVisible(false);
                    e.getPersistentDataContainer().remove(key);
                }
    }

    private void tick() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            health.getScore(p.getName()).setScore((int) Math.ceil(p.getHealth()));
            for (Entity e : p.getNearbyEntities(24, 16, 24))
                if (e instanceof Mob mob) label(mob);
            showItems(p);
        }
    }

    private void label(Mob mob) {
        boolean ours = mob.getPersistentDataContainer().has(key);
        if (!ours && mob.customName() != null) return; // name-tag wale mobs ko mat chhedo
        mob.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        mob.customName(Component.text("\u2764 " + (int) Math.ceil(mob.getHealth()), NamedTextColor.RED));
        mob.setCustomNameVisible(true);
    }

    private void showItems(Player p) {
        Inventory top = p.getOpenInventory().getTopInventory();
        ItemStack[] grid = new ItemStack[10]; // 0-8 grid, 9 result/cursor
        Location base = top.getLocation();
        switch (top.getType()) {
            case WORKBENCH -> {
                for (int i = 0; i < 9; i++) grid[i] = top.getItem(i + 1);
                grid[9] = top.getItem(0);
            }
            case FURNACE, BLAST_FURNACE, SMOKER -> {
                grid[3] = top.getItem(0); // input
                grid[5] = top.getItem(2); // output
                grid[7] = top.getItem(1); // fuel
            }
            case CRAFTING -> {
                if (!usingOwnInventory.contains(p.getUniqueId())) { clear(p.getUniqueId()); return; }
                base = null;
                grid[0] = top.getItem(1); grid[1] = top.getItem(2);
                grid[3] = top.getItem(3); grid[4] = top.getItem(4);
                grid[9] = p.getItemOnCursor().isEmpty() ? top.getItem(0) : p.getItemOnCursor();
            }
            default -> { clear(p.getUniqueId()); return; }
        }
        Location origin = base == null
                ? p.getLocation().add(0, 2.7, 0)
                : base.toBlockLocation().add(0.5, 1.2, 0.5);
        // player ke facing ke hisaab se left-right / aage-peeche
        double yaw = Math.toRadians(Math.round(p.getYaw() / 90f) * 90);
        double rx = -Math.cos(yaw), rz = -Math.sin(yaw);
        double fx = -Math.sin(yaw), fz = Math.cos(yaw);

        Item[] items = shown.computeIfAbsent(p.getUniqueId(), k -> new Item[10]);
        for (int i = 0; i < 10; i++) {
            ItemStack stack = grid[i];
            if (stack == null || stack.isEmpty()) {
                if (items[i] != null) { items[i].remove(); items[i] = null; }
                continue;
            }
            double side = i == 9 ? 0 : (i % 3 - 1) * 0.35;
            double depth = i == 9 ? 0 : (1 - i / 3) * 0.35;
            Location at = origin.clone().add(rx * side + fx * depth, i == 9 ? 0.5 : 0, rz * side + fz * depth);
            if (items[i] == null || !items[i].isValid()) items[i] = spawn(at, stack);
            else {
                items[i].setItemStack(stack.asOne());
                items[i].teleport(at);
                items[i].setVelocity(new org.bukkit.util.Vector());
            }
        }
    }

    private Item spawn(Location at, ItemStack stack) {
        return at.getWorld().spawn(at, Item.class, it -> {
            it.setItemStack(stack.asOne());
            it.setGravity(false);
            it.setVelocity(new org.bukkit.util.Vector());
            it.setPickupDelay(32767);
            it.setCanPlayerPickup(false);
            it.setCanMobPickup(false);
            it.setUnlimitedLifetime(true);
            it.setInvulnerable(true);
            it.setPersistent(false);
            it.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        });
    }

    private void clear(UUID id) {
        Item[] items = shown.remove(id);
        if (items != null) for (Item it : items) if (it != null) it.remove();
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (e.getView().getTopInventory().getType() == InventoryType.CRAFTING)
            usingOwnInventory.add(e.getWhoClicked().getUniqueId());
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        usingOwnInventory.remove(e.getPlayer().getUniqueId());
        clear(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        usingOwnInventory.remove(e.getPlayer().getUniqueId());
        clear(e.getPlayer().getUniqueId());
    }

    // display items ko hopper na uthaye aur aapas me merge na hon
    @EventHandler
    public void onHopper(InventoryPickupItemEvent e) {
        if (e.getItem().getPersistentDataContainer().has(key)) e.setCancelled(true);
    }

    @EventHandler
    public void onMerge(ItemMergeEvent e) {
        if (e.getEntity().getPersistentDataContainer().has(key)
                || e.getTarget().getPersistentDataContainer().has(key)) e.setCancelled(true);
    }
}
