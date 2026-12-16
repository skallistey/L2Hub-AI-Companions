# Alpha 0.1.0 — release notes

**Status:** installable source-patch alpha for L2Hub High Five (ct26_highfive).

## Included

- Safe installer and uninstaller for the L2Hub source checkout.
- Compatibility guard against unknown PhantomSupport.java revisions.
- Validation through the byte-exact patch engine shipped by L2Hub.
- One focused correction: support danger detection reads the actual attack victim through PhantomHunterOutfit.victimOf(monster) rather than a potentially stale monster.getTarget().
- Installation manifest and hash-protected rollback.
- Automated installer tests.

## Not included / not claimed

- No prebuilt server JAR: the server must be rebuilt with the user's own L2Hub/Mobius toolchain.
- No active tank taunt behavior yet.
- No LLM brain replacement or duplicate memory system.
- No claim of successful live-server runtime testing.
- The experimental shadow observer source and its earlier draft patch are not installed by this release.

## Compatibility

The installer targets the public L2Hub High Five module layout and checks the actual source file before writing. If upstream changes the expected line or module layout, it stops without modifying the checkout.

## Install

See [installer/README.md](../installer/README.md).
