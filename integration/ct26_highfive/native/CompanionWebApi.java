package org.l2jmobius.gameserver.managers.phantom;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import org.l2jmobius.gameserver.entity.actor.Player;
import org.l2jmobius.gameserver.entity.item.enums.ItemProcessType;
import org.l2jmobius.gameserver.entity.item.instance.Item;
import org.l2jmobius.commons.threads.ThreadPool;

/**
 * Loopback-only companion management website.
 * All reads and mutations use live Mobius Player/Inventory objects; storeMe()
 * persists through the native character database layer.
 */
public final class CompanionWebApi
{
    private static final Logger LOGGER = Logger.getLogger(CompanionWebApi.class.getName());
    private static final int PORT = 8787;
    private static volatile HttpServer server;
    private static final String TOKEN = createToken();

    private CompanionWebApi() {}

    public static synchronized void start()
    {
        if (server != null) return;
        try
        {
            final HttpServer http = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), PORT), 0);
            http.createContext("/", CompanionWebApi::handle);
            http.setExecutor(java.util.concurrent.Executors.newFixedThreadPool(3, r ->
            {
                final Thread t = new Thread(r, "L2Hub-Companion-Web");
                t.setDaemon(true);
                return t;
            }));
            http.start();
            server = http;
            LOGGER.info("L2Hub Companion Web Control listening at http://127.0.0.1:" + PORT + "/ (loopback only).");
        }
        catch (Exception e)
        {
            LOGGER.log(Level.SEVERE, "Could not start L2Hub Companion Web Control.", e);
        }
    }

    private static String createToken()
    {
        final byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static void handle(HttpExchange x) throws IOException
    {
        try
        {
            if (!x.getRemoteAddress().getAddress().isLoopbackAddress())
            {
                send(x, 403, "text/plain; charset=utf-8", "Loopback only");
                return;
            }
            final String path = x.getRequestURI().getPath();
            if ("/".equals(path) || "/index.html".equals(path))
            {
                try (var in = CompanionWebApi.class.getResourceAsStream("/web/index.html"))
                {
                    if (in == null) { send(x, 500, "text/plain; charset=utf-8", "Web UI resource missing"); return; }
                    final String html = new String(in.readAllBytes(), StandardCharsets.UTF_8)
                        .replace("__L2HUB_TOKEN__", TOKEN)
                        .replace("__L2HUB_API__", "http://127.0.0.1:" + PORT);
                    send(x, 200, "text/html; charset=utf-8", html);
                }
                return;
            }
            if (!path.startsWith("/api/") || !authorized(x))
            {
                send(x, 401, "application/json; charset=utf-8", "{\"error\":\"Unauthorized\"}");
                return;
            }
            if ("GET".equalsIgnoreCase(x.getRequestMethod()) && "/api/health".equals(path))
            {
                send(x, 200, "application/json; charset=utf-8", "{\"ok\":true,\"service\":\"L2Hub Companion Web\",\"chronicle\":\"CT2.6 High Five\"}");
                return;
            }
            if ("GET".equalsIgnoreCase(x.getRequestMethod()) && "/api/companions".equals(path))
            {
                send(x, 200, "application/json; charset=utf-8", companionsJson());
                return;
            }
            final String[] parts = path.split("/");
            if (parts.length >= 5 && "companions".equals(parts[2]))
            {
                final String name = decode(parts[3]);
                if ("GET".equalsIgnoreCase(x.getRequestMethod()) && "inventory".equals(parts[4]))
                {
                    final String json = onGameThread(() -> inventoryJson(name));
                    send(x, 200, "application/json; charset=utf-8", json);
                    return;
                }
                if ("POST".equalsIgnoreCase(x.getRequestMethod()) && "items".equals(parts[4]) && parts.length == 7)
                {
                    final int objectId;
                    try { objectId = Integer.parseInt(parts[5]); }
                    catch (Exception e) { send(x, 400, "application/json; charset=utf-8", error("Invalid item objectId")); return; }
                    final String action = parts[6].toLowerCase(Locale.ROOT);
                    final String result = onGameThread(() -> mutateItem(name, objectId, action));
                    send(x, 200, "application/json; charset=utf-8", result);
                    return;
                }
            }
            send(x, 404, "application/json; charset=utf-8", error("Not found"));
        }
        catch (Exception e)
        {
            LOGGER.log(Level.WARNING, "Companion web request failed.", e);
            send(x, 500, "application/json; charset=utf-8", error("Internal server error"));
        }
        finally
        {
            x.close();
        }
    }

    private static boolean authorized(HttpExchange x)
    {
        final String origin = x.getRequestHeaders().getFirst("Origin");
        if ((origin != null) && !origin.equals("http://127.0.0.1:" + PORT)) return false;
        final String auth = x.getRequestHeaders().getFirst("Authorization");
        return ("Bearer " + TOKEN).equals(auth);
    }

    private static String companionsJson()
    {
        final StringBuilder out = new StringBuilder("{\"companions\":[");
        boolean first = true;
        for (PhantomTemplate t : PhantomData.getInstance().getCompanions())
        {
            if (!PersonalCompanions.personal(t)) continue;
            final Player p = PhantomManager.getInstance().getPhantom(t);
            if (!first) out.append(',');
            first = false;
            out.append("{\"name\":\"").append(esc(t.getName())).append("\",")
                .append("\"role\":\"").append(t.getRole().name()).append("\",")
                .append("\"online\":").append(p != null);
            if (p != null)
            {
                out.append(",\"charId\":").append(p.getId())
                    .append(",\"level\":").append(p.getLevel())
                    .append(",\"className\":\"").append(esc(p.getPlayerClass().name().replace('_', ' '))).append("\"")
                    .append(",\"hp\":").append(percent(p.getCurrentHp(), p.getMaxHp()))
                    .append(",\"mp\":").append(percent(p.getCurrentMp(), p.getMaxMp()))
                    .append(",\"cp\":").append(percent(p.getCurrentCp(), p.getMaxCp()))
                    .append(",\"adena\":").append(p.getAdena());
            }
            out.append('}');
        }
        return out.append("]}").toString();
    }

    private static String inventoryJson(String name)
    {
        final PhantomTemplate t = personalTemplate(name);
        if (t == null) return error("Personal companion not found");
        final Player p = PhantomManager.getInstance().getPhantom(t);
        if (p == null) return error("Companion is offline. Summon it in game before editing inventory.");
        final StringBuilder out = new StringBuilder("{\"companion\":\"").append(esc(p.getName()))
            .append("\",\"charId\":").append(p.getId()).append(",\"adena\":").append(p.getAdena()).append(",\"items\":[");
        boolean first = true;
        for (Item item : p.getInventory().getItems())
        {
            if (!first) out.append(',');
            first = false;
            out.append("{\"objectId\":").append(item.getObjectId())
                .append(",\"itemId\":").append(item.getId())
                .append(",\"name\":\"").append(esc(item.getName())).append("\"")
                .append(",\"count\":").append(item.getCount())
                .append(",\"enchant\":").append(item.getEnchantLevel())
                .append(",\"equipped\":").append(item.isEquipped())
                .append(",\"equipable\":").append(item.isEquipable())
                .append(",\"slot\":\"").append(esc(String.valueOf(item.getTemplate().getBodyPart()))).append("\"")
                .append(",\"icon\":\"").append(esc(item.getTemplate().getIcon())).append("\"}");
        }
        return out.append("]}").toString();
    }

    private static String mutateItem(String name, int objectId, String action)
    {
        final PhantomTemplate t = personalTemplate(name);
        if (t == null) return error("Personal companion not found");
        final Player p = PhantomManager.getInstance().getPhantom(t);
        if (p == null) return error("Companion is offline");
        final Item item = p.getInventory().getItemByObjectId(objectId);
        if ((item == null) || (item.getOwnerId() != p.getId())) return error("Item no longer belongs to this companion");

        switch (action)
        {
            case "equip":
                if (!item.isEquipable() || !item.getTemplate().checkCondition(p, p, true))
                    return error("Item cannot be equipped by this character");
                p.useEquippableItem(item, false);
                break;
            case "unequip":
                if (!item.isEquipped()) return error("Item is not equipped");
                p.getInventory().unEquipItemInSlot(item.getLocationSlot());
                break;
            case "destroy":
                if (item.isEquipped()) return error("Unequip the item before deleting it");
                if (!p.destroyItem(ItemProcessType.DESTROY, item, p, false)) return error("Server rejected item deletion");
                break;
            default:
                return error("Unsupported action");
        }
        p.storeMe();
        return "{\"ok\":true,\"message\":\"Saved through Mobius character persistence\"}";
    }

    private static PhantomTemplate personalTemplate(String name)
    {
        if ((name == null) || name.isBlank()) return null;
        final PhantomTemplate t = PhantomData.getInstance().getTemplate(name);
        return (t != null) && PersonalCompanions.personal(t) ? t : null;
    }

    private static <T> T onGameThread(java.util.concurrent.Callable<T> work) throws Exception
    {
        final CompletableFuture<T> future = new CompletableFuture<>();
        ThreadPool.schedule(() ->
        {
            try { future.complete(work.call()); }
            catch (Throwable e) { future.completeExceptionally(e); }
        }, 0);
        return future.get(8, TimeUnit.SECONDS);
    }

    private static int percent(double value, double max)
    {
        return max <= 0 ? 0 : (int) Math.max(0, Math.min(100, Math.round(value * 100.0 / max)));
    }

    private static String decode(String s)
    {
        try { return java.net.URLDecoder.decode(s, StandardCharsets.UTF_8); }
        catch (Exception e) { return s; }
    }

    private static String esc(String s)
    {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"")
            .replace("\r", "\\r").replace("\n", "\\n").replace("\t", "\\t");
    }

    private static String error(String message)
    {
        return "{\"error\":\"" + esc(message) + "\"}";
    }

    private static void send(HttpExchange x, int status, String type, String body) throws IOException
    {
        final byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        x.getResponseHeaders().set("Content-Type", type);
        x.getResponseHeaders().set("Cache-Control", "no-store");
        x.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        x.sendResponseHeaders(status, bytes.length);
        x.getResponseBody().write(bytes);
    }
}
