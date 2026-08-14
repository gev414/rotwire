# Event-driven local hordes

Rotwire replaces calendar invasions with short-lived combat pressure attached
to each mapped Lost Cities zone. The Hordes remains installed and authoritative for
infection, immunity, cures, and infected-player conversion; only its scheduled
horde event is disabled in the Biohazard profile.

## Player loop

1. An attention event occurs inside a mapped city. PointBlank fire uses the
   resolved server sound and active suppressor attachments; melee and durable
   block breaking use their existing attention ranges.
2. The weather-adjusted attention range becomes short-lived city combat
   pressure. City danger multiplies the gain, so sustained loud action becomes
   riskier as operations progress.
3. Pressure drains rapidly while the city is quiet and still persists safely
   across saves. A short defensive burst burns away; concentrated gunfire that
   crosses the threshold forms one logical pursuit horde and resets its
   pressure. The player receives an on-screen alert as it forms.
4. Loaded zombies project that logical horde into the world. Direct sight and
   new noise refresh tracking confidence. Without either, confidence expires
   and the group investigates the last known position before dispersing. Alerts
   announce the search, successful evasion, and full neutralization.
5. A pursued player entering the capture radius of an operational settlement
   exposes that camp as a possible target. This alone does not start a siege.
6. The camp radio issues an advisory when the horde controller reaches the
   advisory perimeter. Reaching the smaller warning perimeter commits its
   loaded members to the Camp Hub and starts the existing settlement warning.
   The normal active-assault and recovery states handle the remainder.

## Persistence and unloaded chunks

`rotwire_local_hordes` is stored in the Overworld data storage. Each pressure
entry contains its city key, decayed value, last update, cooldown, and optional
active horde. Each horde contains its source city, target player, last known
and logical anchor positions, strength, confidence/search state, settlement
candidate, and materialization epoch.

The controller never force-loads chunks. Physical members exist only in
entity-ticking chunks around an active target. If every member unloads while
the horde still has confidence, it can materialize again after a delay. The
epoch changes at that point, and older members are rejected if their former
chunk later loads; this prevents duplicate groups without keeping the old
chunk active. A resolved horde clears identity from loaded members so they can
remain as ordinary local infected, while stale unloaded members are discarded
on load.

## Default balance

The default pressure gain is `0.035` times the weather-adjusted attention
range. An unsuppressed 96-block shot therefore adds 3.36 pressure at danger
zero, while a suppressed 12-block shot adds 0.42. Each danger level adds 5% to
that gain. The threshold is 100 and quiet decay is 200 per minute, enough to
clear a full meter in 30 seconds. Depending on firing rate, roughly 33-40
unsuppressed shots in a few seconds trigger at danger zero, while a 10-15 shot
defensive burst disappears after the player stops. A resolved city has a
24,000-tick cooldown.

The default group contains eight zombies plus one per danger level, capped at
24. Tracking confidence lasts 1,200 ticks without sight or fresh noise, then
the group searches for another 1,200 ticks. It exposes a camp when the player
comes within 64 blocks, reports at 192 blocks, and commits to a siege at 128.
All values are server-configurable in `rotwire-local-hordes.toml`.
Permission-level-2 operators can inspect the mapped city at their current
position with `/rotwire horde status`; it reports pressure/threshold, remaining
cooldown, active phase, logical strength, and tracking confidence.

## Scheduled-event migration

The Biohazard instance sets The Hordes' `enableHordeEvent = false`, and Rotwire
enforces the same value as the logical server starts so the behavior travels
with the mod release. This option belongs to its Horde Event section and does
not disable the separate infection configuration or Rotwire's cure and
suppressant integration.

Rotwire also clears legacy `CALM` settlement timestamps left by its previous
interval scheduler. Manual siege commands remain available for testing, but
automatic warnings now require an arriving local horde. Active warnings,
assaults, and recoveries already stored in a world continue through their
normal lifecycle.
