package dev.bekagui;

import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

/** A tiny server that, like the real one, drops the open window after InventoryCloseEvent. */
class CloseTest {

    private final Deque<Runnable> nextTick = new ArrayDeque<Runnable>();
    private Inventory serverWindow;

    @Test
    void menuOpenedInsideOnCloseStaysOpenOnTheServer() {
        UUID id = UUID.randomUUID();
        Player[] self = new Player[1];
        Player player = self[0] = proxy(Player.class, (p, m, a) -> {
            switch (m.getName()) {
                case "getUniqueId": return id;
                case "isOnline": return true;
                case "getOpenInventory": return view(self[0]);
                case "openInventory": serverWindow = (Inventory) a[0]; return null;
                default: return fallback(p, m.getName(), a, m.getReturnType());
            }
        });
        BukkitScheduler scheduler = proxy(BukkitScheduler.class, (p, m, a) -> {
            if (m.getName().equals("runTask")) {
                nextTick.add((Runnable) a[1]);
            }
            return null;
        });
        if (Bukkit.getServer() == null) {
            Bukkit.setServer(proxy(Server.class, (p, m, a) -> {
                switch (m.getName()) {
                    case "getLogger": return Logger.getLogger("test");
                    case "isPrimaryThread": return true;
                    case "getScheduler": return scheduler;
                    case "createInventory": return inventory(a);
                    case "getName": case "getVersion": case "getBukkitVersion": return "1.20.4-R0.1-SNAPSHOT";
                    default: return fallback(p, m.getName(), a, m.getReturnType());
                }
            }));
        }
        MenuManager manager = new MenuManager(proxy(Plugin.class, (p, m, a) -> m.getName().equals("getLogger") ? Logger.getLogger("test") : null));
        Menu main = Menu.builder().title("main").rows(6).build();
        manager.open(player, Menu.builder().title("child").rows(1).onClose(v -> manager.open(player, main)).build());
        assertNotNull(serverWindow);

        manager.onClose(new InventoryCloseEvent(view(player)));
        serverWindow = null;                         // what the server does right after the event
        assertNull(manager.view(player));
        assertEquals(1, nextTick.size());

        nextTick.poll().run();
        assertNotNull(serverWindow, "the menu must be open on the server, not only on the client");
        assertSame(main, manager.view(player).menu());
    }

    private InventoryView view(Player player) {
        Inventory top = serverWindow;
        return new InventoryView() {
            @Override public Inventory getTopInventory() { return top; }
            @Override public Inventory getBottomInventory() { return null; }
            @Override public Player getPlayer() { return player; }
            @Override public InventoryType getType() { return InventoryType.CHEST; }
            @Override public String getTitle() { return ""; }
            @Override public String getOriginalTitle() { return ""; }
            @Override public void setTitle(String title) { }
        };
    }

    private static Inventory inventory(Object[] create) {
        return proxy(Inventory.class, (p, m, a) -> {
            switch (m.getName()) {
                case "getHolder": return create[0];
                case "getSize": return create[1];
                default: return fallback(p, m.getName(), a, m.getReturnType());
            }
        });
    }

    private static Object fallback(Object self, String method, Object[] args, Class<?> type) {
        switch (method) {
            case "equals": return self == args[0];
            case "hashCode": return System.identityHashCode(self);
            case "toString": return "proxy";
            default: return type == boolean.class ? (Object) false : type == int.class ? (Object) 0 : type == long.class ? (Object) 0L : null;
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, handler);
    }
}
