# Local Companion Web Control

Status: initial integrated web-control implementation; CI compilation and live-server validation are required before installation.

## What it is

The website is a standalone set of files installed under the server directory:

- `web/companion-control/index.html`
- `web/companion-control/icons/*.webp`

The existing CT 2.6 High Five GameServer serves those static files and its authenticated API from the same loopback listener at `http://127.0.0.1:8787/`. The website is not embedded in `GameServer.jar`, and it is not a second game server, database, or Python service. The HTTP listener is started from the existing L2Hub `PhantomManager.onServerStart()` lifecycle and binds only to IPv4 loopback.

## Data and persistence

The API reads the live personal companion objects managed by L2Hub:

- `PhantomData` identifies configured companion profiles.
- `PersonalCompanions.personal(...)` filters out hunters and unrelated phantom profiles.
- `PhantomManager.getPhantom(...)` resolves the live in-world Player.
- The inventory view reads the native Mobius `PlayerInventory` and `Item` objects.
- Equip/unequip and transfer operations use Mobius inventory methods.
- Mutations call `Player.storeMe()`; the existing Mobius persistence layer writes the character and item state to the configured MySQL database.

The web module deliberately does not write directly to `characters_items` or maintain a shadow item database. This preserves item object IDs, enchantment, augmentation, attributes, ownership and native inventory rules.

## Current API

All API routes require the per-GameServer-start bearer token injected into the locally served page. The token is not committed to the repository or stored in the web assets.

- `GET /api/health`
- `GET /api/companions`
- `GET /api/companions/{name}/inventory`
- `POST /api/companions/{name}/save`
- `POST /api/companions/{name}/items/{objectId}/equip`
- `POST /api/companions/{name}/items/{objectId}/unequip`
- `POST /api/companions/{name}/items/{objectId}/destroy`
- `POST /api/companions/{name}/items/{objectId}/transfer/{recipientName}`

Inventory actions are dispatched onto the GameServer thread pool and revalidate the companion, item object ID and current owner immediately before mutation. Transfers are blocked during combat, between offline companions, for equipped items and quest items. Deletion requires browser confirmation.

## Current boundaries

- The companion must be summoned/in-world to view or change its inventory. Offline companion profiles are listed, but offline inventory editing is not implemented in this first integration.
- This initial website manages the inventory of personal companions only; it does not expose the whole player database or general GM commands.
- Item destruction is irreversible. The UI asks for confirmation.
- Transfer currently moves the selected stack to another summoned personal companion; no partial-stack quantity editor yet.
- The website is local-only. Do not change the bind address to `0.0.0.0` or expose port 8787 to a LAN/WAN without adding a separate authenticated remote-access design.

## Build and installation

The overlay build compiles `CompanionWebApi.java` and the modified `PhantomManager.java`. The component ZIP contains the website as ordinary files under `web/companion-control/`; the installer validates their SHA-256 hashes, backs them up, installs them beside the server, and includes them in rollback. The GameServer JAR contains only the API/server-side code and does not contain the website or its icons.

After a successful CI build and component installation, start/restart the GameServer and open the local URL. The server reads the website from `web/companion-control/` and serves the API on the same origin. The server log reports the listener address. If port 8787 is already occupied, the API logs a startup error and does not affect the rest of the game server.

## Validation required

CI compilation must pass first. Then test on a separate High Five server copy:

1. Start GameServer and open the local URL.
2. Confirm the personal companion roster matches the in-world personal companion set.
3. Summon a companion and verify its item IDs, object IDs, enchant levels and quantities match the native inventory window.
4. Equip and unequip a compatible item; confirm the character window updates.
5. Transfer an item between two summoned companions and confirm both inventories.
6. Destroy a disposable test item and confirm it is gone.
7. Restart GameServer and verify saved changes persisted.
8. Confirm `http://localhost:8787` from a non-loopback device is not reachable.

No live-server test is claimed by this source change alone.
