package org.l2jmobius.gameserver.managers.phantom;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import org.l2jmobius.gameserver.entity.actor.Player;
import org.l2jmobius.gameserver.data.xml.AdminData;
import org.l2jmobius.gameserver.data.xml.ItemData;
import org.l2jmobius.gameserver.entity.item.ItemTemplate;
import org.l2jmobius.gameserver.handler.AdminCommandHandler;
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
    private static final CopyOnWriteArrayList<BlockingQueue<String>> EVENT_CLIENTS = new CopyOnWriteArrayList<>();
    private static final ConcurrentMap<String, String> LAST_COMPANION_SNAPSHOTS = new ConcurrentHashMap<>();
    private static volatile boolean _serverLogBridgeInstalled;

    private CompanionWebApi() {}

    public static synchronized void start()
    {
        if (server != null) return;
        try
        {
            installServerLogBridge();
            final HttpServer http = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), PORT), 0);
            http.createContext("/api/events", CompanionWebApi::handleEvents);
            http.createContext("/", CompanionWebApi::handle);
            http.setExecutor(java.util.concurrent.Executors.newFixedThreadPool(12, r ->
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

    /** Mirrors selected existing PhantomHunterManager records into the web journal in memory only. */
    private static synchronized void installServerLogBridge()
    {
        if (_serverLogBridgeInstalled) return;
        Logger.getLogger(PhantomHunterManager.class.getName()).addHandler(new Handler()
        {
            @Override public void publish(LogRecord record)
            {
                if ((record == null) || (record.getMessage() == null)) return;
                final String message = record.getMessage();
                final String lower = message.toLowerCase(Locale.ROOT);
                if (!lower.contains("сдал хлам") && !lower.contains("купил на призыв") && !lower.contains("junk sale") && !lower.contains("summon purchase")) return;
                final java.util.regex.Matcher actor = java.util.regex.Pattern.compile(":\\s*([^ ]+)\\s*\\((\\d+)\\)").matcher(message);
                String name = "UNKNOWN";
                String level = "0";
                if (actor.find()) { name = actor.group(1); level = actor.group(2); }
                final String type = lower.contains("сдал хлам") || lower.contains("junk sale") ? "PHANTOM_JUNK_SALE" : "PHANTOM_SUMMON_PURCHASE";
                appendTransaction(type, "UNKNOWN", name, 0, 0, message);
                appendEvent(type, "{\"companion\":\"" + esc(name) + "\",\"level\":" + level + ",\"message\":\"" + esc(message) + "\",\"source\":\"GameServer logger\"}");
                publishPushEvent("economy", "{\"companion\":\"" + esc(name) + "\",\"source\":\"GameServer\"}");
            }
            @Override public void flush() {}
            @Override public void close() {}
        });
        _serverLogBridgeInstalled = true;
    }
    private static String createToken()
    {
        final byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** Authenticated Server-Sent Events stream. Each connected browser receives pushed server events. */
    private static void handleEvents(HttpExchange x) throws IOException
    {
        final String token = queryValue(x.getRequestURI().getRawQuery(), "token");
        if (!x.getRemoteAddress().getAddress().isLoopbackAddress() || !("Bearer " + TOKEN).equals(x.getRequestHeaders().getFirst("Authorization")) && !TOKEN.equals(token))
        {
            send(x, 401, "text/plain; charset=utf-8", "Unauthorized");
            x.close();
            return;
        }
        final BlockingQueue<String> queue = new ArrayBlockingQueue<>(32);
        EVENT_CLIENTS.add(queue);
        try
        {
            x.getResponseHeaders().set("Content-Type", "text/event-stream; charset=utf-8");
            x.getResponseHeaders().set("Cache-Control", "no-cache, no-transform");
            x.getResponseHeaders().set("Connection", "keep-alive");
            x.getResponseHeaders().set("X-Accel-Buffering", "no");
            x.sendResponseHeaders(200, 0);
            final var output = x.getResponseBody();
            output.write("retry: 3000\n\n".getBytes(StandardCharsets.UTF_8));
            output.flush();
            while (server != null && !Thread.currentThread().isInterrupted())
            {
                final String event;
                try
                {
                    event = queue.poll(15, TimeUnit.SECONDS);
                }
                catch (InterruptedException e)
                {
                    Thread.currentThread().interrupt();
                    break;
                }
                final String frame = event == null ? ": keepalive\n\n" : "data: " + event + "\n\n";
                output.write(frame.getBytes(StandardCharsets.UTF_8));
                output.flush();
            }
        }
        catch (IOException disconnected)
        {
            // Browser closed the stream; this is a normal disconnect.
        }
        finally
        {
            EVENT_CLIENTS.remove(queue);
            x.close();
        }
    }

    private static String queryValue(String query, String key)
    {
        if (query == null) return "";
        for (String pair : query.split("&"))
        {
            final int equals = pair.indexOf('=');
            if ((equals > 0) && key.equals(decode(pair.substring(0, equals))))
            {
                return decode(pair.substring(equals + 1));
            }
        }
        return "";
    }

    /** Publish a compact event to every connected browser without client-side polling. */
    private static void publishEvent(String type, String payload)
    {
        appendEvent(type, payload);
        final String event = "{\"type\":\"" + esc(type) + "\",\"payload\":" + payload + "}";
        for (BlockingQueue<String> queue : EVENT_CLIENTS)
        {
            if (!queue.offer(event))
            {
                queue.poll();
                queue.offer(event);
            }
        }
    }

    /** Pushes transient UI state without creating duplicate persistent log files. */
    private static void publishPushEvent(String type, String payload)
    {
        final String event = "{\"type\":\"" + esc(type) + "\",\"payload\":" + payload + "}";
        for (BlockingQueue<String> queue : EVENT_CLIENTS)
        {
            if (!queue.offer(event)) { queue.poll(); queue.offer(event); }
        }
    }

    /** Emits a push only when a live companion's health/mana bucket, level, Adena or death state changes. */
    // Five-percent HP/MP buckets prevent one-second combat ticks from flooding SSE and the persistent event journal.
    public static void publishCompanionSnapshot(Player companion)
    {
        if (companion == null) return;
        final boolean dead = companion.isDead();
        final long adena = companion.getAdena();
        final String snapshot = companion.getLevel() + "|" + adena + "|" + dead;
        final String previous = LAST_COMPANION_SNAPSHOTS.put(companion.getName(), snapshot);
        if (!snapshot.equals(previous))
        {
            // Status pushes are transient; do not append a second persistent server log for combat ticks.
            publishPushEvent("phantom-status", "{\"name\":\"" + esc(companion.getName()) + "\",\"level\":" + companion.getLevel()
                + ",\"adena\":" + adena + ",\"dead\":" + dead + "}");
        }
    }

    /** Public bridge for lifecycle events emitted by the live phantom manager. */
    public static void publishGameEvent(String type, String name, String status)
    {
        if ("phantom".equals(type) && (("dismissed".equals(status)) || ("released".equals(status))))
        {
            LAST_COMPANION_SNAPSHOTS.remove(name);
        }
        publishEvent(type, "{\"name\":\"" + esc(name) + "\",\"status\":\"" + esc(status) + "\"}");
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
            if (path.startsWith("/api/"))
            {
                if (!authorized(x))
                {
                    send(x, 401, "application/json; charset=utf-8", "{\"error\":\"Unauthorized\"}");
                    return;
                }
            }
            else
            {
                if ("GET".equalsIgnoreCase(x.getRequestMethod()))
                {
                    serveStatic(x, path);
                    return;
                }
                send(x, 405, "text/plain; charset=utf-8", "Method not allowed");
                return;
            }
            if ("GET".equalsIgnoreCase(x.getRequestMethod()) && "/api/health".equals(path))
            {
                send(x, 200, "application/json; charset=utf-8", "{\"ok\":true,\"service\":\"L2Hub Companion Web\",\"chronicle\":\"CT2.6 High Five\"}");
                return;
            }
            if ("GET".equalsIgnoreCase(x.getRequestMethod()) && "/api/companions".equals(path))
            {
                final String json = onGameThread(() -> companionsJson());
                send(x, 200, "application/json; charset=utf-8", json);
                return;
            }
            if ("GET".equalsIgnoreCase(x.getRequestMethod()) && "/api/phantoms".equals(path))
            {
                final String json = onGameThread(() -> phantomsJson());
                send(x, 200, "application/json; charset=utf-8", json);
                return;
            }
            if ("GET".equalsIgnoreCase(x.getRequestMethod()) && "/api/economy".equals(path))
            {
                final String json = onGameThread(() -> economyJson());
                send(x, 200, "application/json; charset=utf-8", json);
                return;
            }
            if ("GET".equalsIgnoreCase(x.getRequestMethod()) && "/api/transactions".equals(path))
            {
                send(x, 200, "application/json; charset=utf-8", transactionsJson());
                return;
            }
            if ("GET".equalsIgnoreCase(x.getRequestMethod()) && "/api/events/history".equals(path))
            {
                send(x, 200, "application/json; charset=utf-8", eventsJson());
                return;
            }
            if ("GET".equalsIgnoreCase(x.getRequestMethod()) && "/api/shop/offers".equals(path))
            {
                send(x, 200, "application/json; charset=utf-8", onGameThread(() -> shopOffersJson()));
                return;
            }
            if ("GET".equalsIgnoreCase(x.getRequestMethod()) && "/api/gm/online".equals(path))
            {
                send(x, 200, "application/json; charset=utf-8", onGameThread(() -> onlineGmsJson()));
                return;
            }
            if ("POST".equalsIgnoreCase(x.getRequestMethod()) && "/api/gm/execute".equals(path))
            {
                final String body = new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                final String gmName = formValue(body, "gmName");
                final String command = formValue(body, "command");
                final String result = onGameThread(() -> executeGmCommand(gmName, command));
                send(x, 200, "application/json; charset=utf-8", result);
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
                if ("POST".equalsIgnoreCase(x.getRequestMethod()) && "save".equals(parts[4]))
                {
                    final String result = onGameThread(() -> saveCompanion(name));
                    send(x, 200, "application/json; charset=utf-8", result);
                    return;
                }
                if ("POST".equalsIgnoreCase(x.getRequestMethod()) && "buy".equals(parts[4]))
                {
                    final String body = new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                    final int itemId;
                    final long packs;
                    try
                    {
                        itemId = Integer.parseInt(formValue(body, "itemId"));
                        packs = Long.parseLong(formValue(body, "packs"));
                    }
                    catch (NumberFormatException e)
                    {
                        send(x, 400, "application/json; charset=utf-8", error("Invalid item ID or Multisell pack count"));
                        return;
                    }
                    final String result = onGameThread(() -> buyCompanionItem(name, itemId, packs));
                    send(x, 200, "application/json; charset=utf-8", result);
                    return;
                }
                if ("POST".equalsIgnoreCase(x.getRequestMethod()) && "sell-junk".equals(parts[4]))
                {
                    final String result = onGameThread(() -> sellJunk(name));
                    send(x, 200, "application/json; charset=utf-8", result);
                    return;
                }
                if ("POST".equalsIgnoreCase(x.getRequestMethod()) && "items".equals(parts[4]) && (parts.length == 7 || parts.length == 8))
                {
                    final int objectId;
                    try { objectId = Integer.parseInt(parts[5]); }
                    catch (Exception e) { send(x, 400, "application/json; charset=utf-8", error("Invalid item objectId")); return; }
                    final String action = parts[6].toLowerCase(Locale.ROOT);
                    final String target = parts.length == 8 ? decode(parts[7]) : null;
                    final String result = onGameThread(() -> "transfer".equals(action) ? transferItem(name, objectId, target) : mutateItem(name, objectId, action));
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

    /**
     * Serves the independently installed website from <server>/web/companion-control.
     * Only the HTML entry point receives the per-start API token; image assets remain static files.
     */
    private static void serveStatic(HttpExchange x, String requestPath) throws IOException
    {
        // GameServer is commonly launched with its working directory set to <server>/game,
        // while the installer deliberately places the website beside game/ and login/.
        // Resolve the website by walking upward from the actual process working directory.
        Path root = null;
        Path probe = Path.of("").toAbsolutePath().normalize();
        for (int depth = 0; (probe != null) && (depth < 8); depth++, probe = probe.getParent())
        {
            final Path candidate = probe.resolve("web").resolve("companion-control").normalize();
            if (Files.isRegularFile(candidate.resolve("index.html")))
            {
                root = candidate;
                break;
            }
        }
        if (root == null)
        {
            LOGGER.warning("Companion website not found. Working directory=" + Path.of("").toAbsolutePath()
                + "; expected <server>/web/companion-control/index.html");
            send(x, 404, "text/plain; charset=utf-8", "Companion website files not found. Check server/web/companion-control.");
            return;
        }
        final String relative = ("/".equals(requestPath) || "/index.html".equals(requestPath))
            ? "index.html" : requestPath.startsWith("/") ? requestPath.substring(1) : requestPath;
        final Path file = root.resolve(relative).normalize();
        if (!file.startsWith(root) || !Files.isRegularFile(file))
        {
            send(x, 404, "text/plain; charset=utf-8", "Not found");
            return;
        }
        final byte[] bytes = Files.readAllBytes(file);
        if ("index.html".equals(relative))
        {
            final String html = new String(bytes, StandardCharsets.UTF_8)
                .replace("__L2HUB_TOKEN__", TOKEN)
                .replace("__L2HUB_API__", "http://127.0.0.1:" + PORT);
            send(x, 200, "text/html; charset=utf-8", html);
            return;
        }
        final String lower = file.getFileName().toString().toLowerCase(Locale.ROOT);
        final String type = lower.endsWith(".webp") ? "image/webp"
            : lower.endsWith(".png") ? "image/png"
            : lower.endsWith(".jpg") || lower.endsWith(".jpeg") ? "image/jpeg"
            : lower.endsWith(".svg") ? "image/svg+xml"
            : lower.endsWith(".css") ? "text/css; charset=utf-8"
            : lower.endsWith(".js") ? "application/javascript; charset=utf-8"
            : "application/octet-stream";
        x.getResponseHeaders().set("Content-Type", type);
        x.getResponseHeaders().set("Cache-Control", "public, max-age=3600");
        x.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        x.sendResponseHeaders(200, bytes.length);
        x.getResponseBody().write(bytes);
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
            final Player owner = PhantomCompanionManager.getInstance().ownerOf(t);
            if ((owner == null) || !PhantomCompanionManager.getInstance().isPartiedWith(owner, t)) continue;
            final Player p = PhantomManager.getInstance().getPhantom(t);
            if (p == null) continue;
            if (!first) out.append(',');
            first = false;
            out.append("{\"name\":\"").append(esc(t.getName())).append("\",")
                .append("\"role\":\"").append(t.getRole().name()).append("\",")
                .append("\"online\":true")
                .append(",\"charId\":").append(p.getId())
                .append(",\"level\":").append(p.getLevel())
                .append(",\"className\":\"").append(esc(p.getPlayerClass().name().replace('_', ' '))).append("\"")
                .append(",\"adena\":").append(p.getAdena())
                .append('}');
        }
        return out.append("]}").toString();
    }

    /** All configured phantom templates, including non-personal companions and hunters. */
    private static String phantomsJson()
    {
        final StringBuilder out = new StringBuilder("{\"phantoms\":[");
        boolean first = true;
        for (PhantomTemplate t : PhantomData.getInstance().getTemplates())
        {
            final Player p = PhantomManager.getInstance().getPhantom(t);
            if (!first) out.append(',');
            first = false;
            out.append("{\"name\":\"").append(esc(t.getName())).append("\",")
                .append("\"role\":\"").append(t.getRole().name()).append("\",")
                .append("\"kind\":\"").append(t.isHunter() ? "hunter" : PersonalCompanions.personal(t) ? "personal" : "companion").append("\",")
                .append("\"online\":").append(p != null);
            if (p != null)
            {
                out.append(",\"level\":").append(p.getLevel())
                    .append(",\"className\":\"").append(esc(p.getPlayerClass().name().replace('_', ' '))).append("\"")
                    .append(",\"hp\":").append(percent(p.getCurrentHp(), p.getMaxHp()))
                    .append(",\"mp\":").append(percent(p.getCurrentMp(), p.getMaxMp()))
                    .append(",\"adena\":").append(p.getAdena());
            }
            out.append('}');
        }
        return out.append("]}").toString();
    }

    /** Read-only live Adena overview. This endpoint never changes balances or grants items. */
    /** Current balances split between personal companions in the owner's active party and other phantoms. */
    private static String economyJson()
    {
        final StringBuilder personal = new StringBuilder("[");
        final StringBuilder phantoms = new StringBuilder("[");
        boolean firstPersonal = true;
        boolean firstPhantom = true;
        long personalTotal = 0;
        long phantomTotal = 0;
        for (PhantomTemplate t : PhantomData.getInstance().getTemplates())
        {
            final Player p = PhantomManager.getInstance().getPhantom(t);
            if (p == null) continue;
            final long adena = p.getAdena();
            if (PersonalCompanions.personal(t))
            {
                final Player owner = PhantomCompanionManager.getInstance().ownerOf(t);
                if ((owner == null) || !PhantomCompanionManager.getInstance().isPartiedWith(owner, t)) continue;
                if (!firstPersonal) personal.append(',');
                firstPersonal = false;
                personal.append("{\"name\":\"").append(esc(p.getName())).append("\",\"adena\":").append(adena)
                    .append(",\"level\":").append(p.getLevel()).append('}');
                personalTotal += adena;
            }
            else
            {
                if (!firstPhantom) phantoms.append(',');
                firstPhantom = false;
                phantoms.append("{\"name\":\"").append(esc(p.getName())).append("\",\"adena\":").append(adena)
                    .append(",\"level\":").append(p.getLevel()).append('}');
                phantomTotal += adena;
            }
        }
        return "{\"companions\":" + personal.append(']') + ",\"phantoms\":" + phantoms.append(']')
            + ",\"totalAdena\":" + (personalTotal + phantomTotal)
            + ",\"personalAdena\":" + personalTotal + ",\"phantomAdena\":" + phantomTotal
            + ",\"ledgerAvailable\":true,\"purchasesAvailable\":true,\"salesAvailable\":true}";
    }

    private static String shopOffersJson()
    {
        final StringBuilder out = new StringBuilder("{\"offers\":[");
        boolean first = true;
        for (Map.Entry<Integer, PersonalCompanionLiveShop.Offer> item : PersonalCompanionLiveShop.allOffers().entrySet())
        {
            final ItemTemplate template = ItemData.getInstance().getTemplate(item.getKey());
            if (template == null) continue;
            final PersonalCompanionLiveShop.Offer offer = item.getValue();
            if (!first) out.append(',');
            first = false;
            out.append("{\"itemId\":").append(item.getKey())
                .append(",\"name\":\"").append(esc(template.getName()))
                .append("\",\"listId\":").append(offer.listId())
                .append(",\"entryId\":").append(offer.entryId())
                .append(",\"productCount\":").append(offer.productCount())
                .append(",\"adenaCount\":").append(offer.adenaCount())
                .append(",\"unitPrice\":").append((double) offer.adenaCount() / Math.max(1, offer.productCount()))
                .append('}');
        }
        return out.append("],\"maxPacks\":").append(PersonalCompanionLiveShop.maxPacks()).append('}').toString();
    }

    private static String buyCompanionItem(String name, int itemId, long packs)
    {
        final PhantomTemplate template = personalTemplate(name);
        if (template == null) return error("Personal companion not found");
        final Player owner = PhantomCompanionManager.getInstance().ownerOf(template);
        final Player companion = PhantomManager.getInstance().getPhantom(template);
        if ((owner == null) || (companion == null)) return error("Companion owner or live character is unavailable");
        final PersonalCompanionLiveShop.PurchaseResult result = PersonalCompanionLiveShop.buy(companion, itemId, packs);
        return "{\"ok\":" + result.success() + ",\"message\":\"" + esc(result.message())
            + "\",\"itemId\":" + result.itemId() + ",\"quantity\":" + result.quantity()
            + ",\"unitPrice\":" + result.unitPrice() + ",\"totalAdenaSpent\":" + result.totalPrice()
            + ",\"adenaBefore\":" + result.adenaBefore() + ",\"adenaAfter\":" + result.adenaAfter() + "}";
    }

    /** Records Adena-paid companion-to-companion sales in the same economy journal as GM Shop purchases. */
    static void recordCompanionTrade(Player seller, Player buyer, Item item, long quantity, long price,
        long buyerBefore, long buyerAfter, long sellerBefore, long sellerAfter)
    {
        if ((seller == null) || (buyer == null) || (item == null) || (quantity <= 0) || (price <= 0))
        {
            return;
        }
        final String line = "{\"time\":\"" + Instant.now().toString() + "\",\"type\":\"COMPANION_TRADE\","
            + "\"seller\":\"" + esc(seller.getName()) + "\",\"buyer\":\"" + esc(buyer.getName())
            + "\",\"itemId\":" + item.getId() + ",\"itemName\":\"" + esc(item.getName())
            + "\",\"quantity\":" + quantity + ",\"totalAdena\":" + price
            + ",\"buyerAdenaBefore\":" + buyerBefore + ",\"buyerAdenaAfter\":" + buyerAfter
            + ",\"sellerAdenaBefore\":" + sellerBefore + ",\"sellerAdenaAfter\":" + sellerAfter + "}";
        try
        {
            appendBoundedJournal(webDataDirectory().resolve("transactions.jsonl"),
                webDataDirectory().resolve("transactions.archive.jsonl"), line);
        }
        catch (IOException e)
        {
            LOGGER.log(Level.WARNING, "Could not append companion-to-companion trade transaction.", e);
        }
        publishEvent("economy", "{\"type\":\"COMPANION_TRADE\",\"seller\":\"" + esc(seller.getName())
            + "\",\"buyer\":\"" + esc(buyer.getName()) + "\",\"itemId\":" + item.getId()
            + ",\"quantity\":" + quantity + ",\"adena\":" + price + "}");
    }

    /** Called by the live shop transaction wrapper so manual and automatic purchases share one ledger. */
    static void recordPurchase(Player companion, int itemId, PersonalCompanionLiveShop.PurchaseResult result)
    {
        if ((companion == null) || (result == null)) return;
        final PhantomTemplate companionTemplate = PhantomData.getInstance().getTemplate(companion.getName());
        final Player owner = companionTemplate == null ? null : PhantomCompanionManager.getInstance().ownerOf(companionTemplate);
        final ItemTemplate template = ItemData.getInstance().getTemplate(itemId);
        final String itemName = template == null ? ("Item " + itemId) : template.getName();
        final String ownerName = owner == null ? "UNKNOWN" : owner.getName();
        final String status = result.success() ? "SUCCESS" : ("FAILED: " + result.message());
        appendPurchaseTransaction(ownerName, companion.getName(), itemId, itemName, result.quantity(),
            result.unitPrice(), result.totalPrice(), result.adenaBefore(), result.adenaAfter(), status);
        publishEvent("economy", "{\"companion\":\"" + esc(companion.getName()) + "\",\"itemId\":" + itemId
            + ",\"quantity\":" + result.quantity() + ",\"adenaAfter\":" + result.adenaAfter()
            + ",\"status\":\"" + esc(status) + "\"}");
    }

    private static synchronized void appendPurchaseTransaction(String owner, String companion, int itemId,
        String itemName, long quantity, double unitPrice, long totalPrice, long before, long after, String result)
    {
        final String line = "{\"time\":\"" + Instant.now().toString() + "\",\"type\":\"MULTISELL_PURCHASE\","
            + "\"owner\":\"" + esc(owner) + "\",\"companion\":\"" + esc(companion) + "\",\"itemId\":" + itemId
            + ",\"itemName\":\"" + esc(itemName) + "\",\"quantity\":" + quantity + ",\"unitPrice\":" + unitPrice
            + ",\"totalAdenaSpent\":" + Math.max(0, before - after) + ",\"expectedAdenaCost\":" + totalPrice + ",\"adenaBefore\":" + before
            + ",\"adenaAfter\":" + after + ",\"result\":\"" + esc(result) + "\"}";
        try
        {
            appendBoundedJournal(webDataDirectory().resolve("transactions.jsonl"),
                webDataDirectory().resolve("transactions.archive.jsonl"), line);
        }
        catch (IOException e)
        {
            LOGGER.log(Level.WARNING, "Could not append companion Multisell transaction.", e);
        }
    }

    private static String onlineGmsJson()
    {
        final StringBuilder out = new StringBuilder("{\"gms\":[");
        boolean first = true;
        for (Player gm : liveGmPlayers())
        {
            if ((gm == null) || !gm.isOnline() || !gm.isGM()) continue;
            if (!first) out.append(',');
            first = false;
            out.append('"').append(esc(gm.getName())).append('"');
        }
        return out.append("]}").toString();
    }

    /** Enumerate the actual live GameServer player registry; AdminData's GM cache can omit an already-online GM. */
    private static List<Player> liveGmPlayers()
    {
        for (String className : new String[] { "org.l2jmobius.gameserver.world.World", "org.l2jmobius.gameserver.model.World" })
        {
            try
            {
                final Class<?> type = Class.forName(className);
                final Object world = type.getMethod("getInstance").invoke(null);
                final Object result = type.getMethod("getPlayers").invoke(world);
                final List<Player> players = new ArrayList<>();
                if (result instanceof Iterable<?> iterable)
                {
                    for (Object value : iterable) if (value instanceof Player player) players.add(player);
                    return players;
                }
                if (result instanceof Map<?, ?> map)
                {
                    for (Object value : map.values()) if (value instanceof Player player) players.add(player);
                    return players;
                }
            }
            catch (ReflectiveOperationException ignored)
            {
                // Try the other known Mobius World package before falling back to AdminData.
            }
        }
        return new ArrayList<>(AdminData.getInstance().getAllGms(false));
    }

    /** Dispatch through Mobius' native AdminCommandHandler, which enforces GM and access-level rights. */
    private static String executeGmCommand(String gmName, String command)
    {
        if ((gmName == null) || gmName.isBlank() || (command == null) || command.isBlank()
            || (command.length() > 256) || command.contains("\n") || command.contains("\r"))
        {
            return error("GM character and one-line admin command are required");
        }
        final Player gm = liveGmPlayers().stream()
            .filter(p -> (p != null) && p.isOnline() && p.isGM() && p.getName().equalsIgnoreCase(gmName.trim()))
            .findFirst().orElse(null);
        if (gm == null) return error("Selected GM character is not online or has no GM status");
        final String normalizedCommand = command.trim().replaceAll("\\s+", " ");
        final String commandKey = normalizedCommand.split(" ", 2)[0];
        if (!commandKey.startsWith("admin_") || (commandKey.length() <= 6))
        {
            return error("Only native admin_* commands are accepted");
        }
        if (AdminCommandHandler.getInstance().getHandler(commandKey) == null)
        {
            return error("Unknown native GM command: " + commandKey);
        }
        if (!AdminData.getInstance().hasAccess(commandKey, gm.getAccessLevel()))
        {
            return error("This GM character does not have access to: " + commandKey);
        }
        final boolean requiresConfirmation = AdminData.getInstance().requireConfirm(commandKey);
        AdminCommandHandler.getInstance().onCommand(gm, normalizedCommand, true);
        final String status = requiresConfirmation ? "AWAITING_CONFIRMATION" : "DISPATCHED";
        appendTransaction("GM_COMMAND_" + status, gm.getName(), "", 0, 0, normalizedCommand);
        publishEvent("gm", "{\"gm\":\"" + esc(gm.getName()) + "\",\"command\":\"" + esc(normalizedCommand) + "\",\"status\":\"" + status + "\"}");
        final String message = requiresConfirmation ? "Команда ожидает подтверждения в игре." : "Команда отправлена штатному AdminCommandHandler.";
        return "{\"ok\":true,\"message\":\"" + esc(message) + "\",\"gm\":\"" + esc(gm.getName()) + "\"}";
    }

    private static String formValue(String body, String key)
    {
        if (body == null) return "";
        for (String pair : body.split("&"))
        {
            final int equals = pair.indexOf('=');
            if ((equals > 0) && key.equals(decode(pair.substring(0, equals))))
            {
                return decode(pair.substring(equals + 1));
            }
        }
        return "";
    }

    /** Executes the existing strict allow-list sale policy for the companion's real owner. */
    // The owner is resolved from PhantomCompanionManager's live summon registry, never from browser input.
    private static String sellJunk(String name)
    {
        final PhantomTemplate template = personalTemplate(name);
        if (template == null) return error("Personal companion not found");
        final Player owner = PhantomCompanionManager.getInstance().ownerOf(template);
        final Player companion = PhantomManager.getInstance().getPhantom(template);
        if ((owner == null) || (companion == null)) return error("Companion owner or live character is unavailable");
        final long before = companion.getAdena();
        final String message = PersonalCompanionJunkSale.sell(owner, name);
        final long after = companion.getAdena();
        if (after > before)
        {
            companion.storeMe();
            appendTransaction("JUNK_SALE", owner.getName(), companion.getName(), before, after, message);
            publishEvent("economy", "{\"companion\":\"" + esc(companion.getName()) + "\",\"adena\":" + after + "}");
        }
        return "{\"ok\":true,\"message\":\"" + esc(message) + "\",\"adenaBefore\":" + before + ",\"adenaAfter\":" + after + "}";
    }

    private static synchronized void appendTransaction(String type, String owner, String companion, long before, long after, String message)
    {
        final String line = "{\"time\":\"" + Instant.now().toString() + "\",\"type\":\"" + esc(type)
            + "\",\"owner\":\"" + esc(owner) + "\",\"companion\":\"" + esc(companion)
            + "\",\"adenaBefore\":" + before + ",\"adenaAfter\":" + after
            + ",\"adenaDelta\":" + (after - before) + ",\"message\":\"" + esc(message) + "\"}";
        try
        {
            appendBoundedJournal(webDataDirectory().resolve("transactions.jsonl"),
                webDataDirectory().resolve("transactions.archive.jsonl"), line);
        }
        catch (IOException e)
        {
            LOGGER.log(Level.WARNING, "Could not append companion web transaction ledger.", e);
        }
    }

    /**
     * Keeps only the newest 50 records in the active journal. Older lines are appended
     * to a separate archive file and are never loaded by the web panel.
     * The active file is therefore bounded, even when migrating an older unbounded journal.
     */
    /** Migrates any legacy oversized journal on first read and returns only its newest 50 rows. */
    private static synchronized List<String> readRecentJournal(Path active, Path archive) throws IOException
    {
        if (!Files.isRegularFile(active))
        {
            return List.of();
        }
        final List<String> records = new ArrayList<>(Files.readAllLines(active, StandardCharsets.UTF_8));
        if (records.size() > 50)
        {
            final List<String> older = new ArrayList<>(records.subList(0, records.size() - 50));
            final List<String> recent = new ArrayList<>(records.subList(records.size() - 50, records.size()));
            Files.writeString(archive, String.join(System.lineSeparator(), older) + System.lineSeparator(),
                StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            Files.writeString(active, String.join(System.lineSeparator(), recent) + System.lineSeparator(),
                StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            return recent;
        }
        return records;
    }

    private static synchronized void appendBoundedJournal(Path active, Path archive, String line) throws IOException
    {
        Files.createDirectories(active.getParent());
        final List<String> records = Files.isRegularFile(active)
            ? new ArrayList<>(Files.readAllLines(active, StandardCharsets.UTF_8)) : new ArrayList<>();
        final List<String> older = new ArrayList<>();
        if (records.size() > 50)
        {
            older.addAll(records.subList(0, records.size() - 50));
            records.subList(0, records.size() - 50).clear();
        }
        records.add(line);
        if (records.size() > 50)
        {
            older.add(records.remove(0));
        }
        if (!older.isEmpty())
        {
            Files.writeString(archive, String.join(System.lineSeparator(), older) + System.lineSeparator(),
                StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            Files.writeString(active, String.join(System.lineSeparator(), records) + System.lineSeparator(),
                StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
        }
        else
        {
            Files.writeString(active, line + System.lineSeparator(), StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        }
    }

    private static Path webDataDirectory()
    {
        Path probe = Path.of("").toAbsolutePath().normalize();
        for (int depth = 0; (probe != null) && (depth < 8); depth++, probe = probe.getParent())
        {
            if (Files.isDirectory(probe.resolve("game")) && Files.isDirectory(probe.resolve("login")))
            {
                return probe.resolve(".l2hub-web-console");
            }
        }
        return Path.of(".l2hub-web-console").toAbsolutePath().normalize();
    }

    private static void appendEvent(String type, String payload)
    {
        final String line = "{\"time\":\"" + Instant.now().toString() + "\",\"type\":\"" + esc(type) + "\",\"payload\":" + payload + "}";
        try
        {
            appendBoundedJournal(webDataDirectory().resolve("events.jsonl"),
                webDataDirectory().resolve("events.archive.jsonl"), line);
        }
        catch (IOException e)
        {
            LOGGER.log(Level.WARNING, "Could not append companion web event journal.", e);
        }
    }

    private static String eventsJson()
    {
        final StringBuilder out = new StringBuilder("{\"events\":[");
        try
        {
            final Path file = webDataDirectory().resolve("events.jsonl");
            if (Files.isRegularFile(file))
            {
                boolean first = true;
                for (String line : readRecentJournal(file, webDataDirectory().resolve("events.archive.jsonl")))
                {
                    if (line.isBlank()) continue;
                    if (!first) out.append(',');
                    first = false;
                    out.append(line);
                }
            }
        }
        catch (IOException e)
        {
            LOGGER.log(Level.WARNING, "Could not read companion web event journal.", e);
        }
        return out.append("]}").toString();
    }

    private static String transactionsJson()
    {
        final StringBuilder out = new StringBuilder("{\"transactions\":[");
        try
        {
            final Path ledger = webDataDirectory().resolve("transactions.jsonl");
            if (Files.isRegularFile(ledger))
            {
                boolean first = true;
                for (String line : readRecentJournal(ledger, webDataDirectory().resolve("transactions.archive.jsonl")))
                {
                    if (line.isBlank()) continue;
                    if (!first) out.append(',');
                    first = false;
                    out.append(line);
                }
            }
        }
        catch (IOException e)
        {
            LOGGER.log(Level.WARNING, "Could not read companion web transaction ledger.", e);
        }
        return out.append("]}").toString();
    }

    private static String saveCompanion(String name)
    {
        final PhantomTemplate t = personalTemplate(name);
        if (t == null) return error("Personal companion not found");
        final Player p = PhantomManager.getInstance().getPhantom(t);
        if (p == null) return error("Companion is offline");
        p.storeMe();
        publishEvent("companion", "{\"name\":\"" + esc(p.getName()) + "\"}");
        return "{\"ok\":true,\"message\":\"Character and inventory saved to the configured Mobius database\"}";
    }

    private static String normalizeIconName(String icon)
    {
        if (icon == null)
        {
            return "";
        }
        return icon.regionMatches(true, 0, "icon.", 0, 5) ? icon.substring(5) : icon;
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
            if (item.getId() == 57) continue; // Adena is shown separately above the item grid.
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
                .append(",\"icon\":\"").append(esc(normalizeIconName(item.getTemplate().getIcon()))).append("\"}");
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
        if (item == null) return error("Предмет уже отсутствует в инвентаре напарника. Обнови инвентарь.");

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
        publishEvent("inventory", "{\"name\":\"" + esc(p.getName()) + "\"}");
        return "{\"ok\":true,\"message\":\"Saved through Mobius character persistence\"}";
    }

    private static String transferItem(String donorName, int objectId, String recipientName)
    {
        final PhantomTemplate donorTemplate = personalTemplate(donorName);
        final PhantomTemplate recipientTemplate = personalTemplate(recipientName);
        if ((donorTemplate == null) || (recipientTemplate == null) || donorTemplate == recipientTemplate)
            return error("Choose another personal companion");
        final Player donor = PhantomManager.getInstance().getPhantom(donorTemplate);
        final Player recipient = PhantomManager.getInstance().getPhantom(recipientTemplate);
        if ((donor == null) || (recipient == null)) return error("Both companions must be summoned");
        if (donor.isInCombat() || recipient.isInCombat()) return error("Item transfer is blocked during combat");
        final Item item = donor.getInventory().getItemByObjectId(objectId);
        if ((item == null) || item.isEquipped() || item.isQuestItem())
            return error("This item cannot be transferred");
        try
        {
            final Object source = donor.getInventory();
            final Object target = recipient.getInventory();
            for (java.lang.reflect.Method method : source.getClass().getMethods())
            {
                final Class<?>[] p = method.getParameterTypes();
                if (!method.getName().equals("transferItem") || (p.length != 6) || (p[0] != ItemProcessType.class)
                    || ((p[1] != int.class) && (p[1] != Integer.class))
                    || ((p[2] != long.class) && (p[2] != Long.class))
                    || !p[3].isAssignableFrom(target.getClass()) || !p[4].isAssignableFrom(donor.getClass()))
                    continue;
                final Object moved = method.invoke(source, ItemProcessType.TRANSFER, item.getObjectId(), item.getCount(), target, donor, null);
                if (moved == null) return error("Mobius rejected the item transfer");
                donor.storeMe();
                recipient.storeMe();
                publishEvent("inventory", "{\"name\":\"" + esc(donor.getName()) + "\"}");
                publishEvent("inventory", "{\"name\":\"" + esc(recipient.getName()) + "\"}");
                return "{\"ok\":true,\"message\":\"Transferred to " + esc(recipient.getName()) + "\"}";
            }
        }
        catch (Exception e)
        {
            LOGGER.log(Level.WARNING, "Companion web item transfer failed.", e);
        }
        return error("Native inventory transfer method was not available");
    }

    /** Resolve only a personal companion that is currently a member of its real owner's party. */
    private static PhantomTemplate personalTemplate(String name)
    {
        if ((name == null) || name.isBlank()) return null;
        final PhantomTemplate t = PhantomData.getInstance().getTemplate(name);
        if ((t == null) || !PersonalCompanions.personal(t)) return null;
        final Player owner = PhantomCompanionManager.getInstance().ownerOf(t);
        return (owner != null) && PhantomCompanionManager.getInstance().isPartiedWith(owner, t) ? t : null;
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
