# Architecture

## 1. System purpose and boundary

Rotwire is an integration and gameplay mod for a curated Minecraft 1.21.1
NeoForge modpack. It owns the behaviors that must coordinate several other
mods, while leaving their native systems in charge of the domains they already
model well.

Rotwire owns:

- deterministic, persistent Lost Cities building encounters;
- the Brute boss, its AI, projectile, rendering, loot, and encounter role;
- radio-gated FTB Quests tasks and atomic physical submissions;
- persistent delayed courier rewards and choice delivery UI;
- the Radio Transmitter block and its calibration state;
- infection cure/suppressant items integrated with The Hordes;
- persistent per-city pressure and event-driven pursuit hordes;
- carried-weight tiers, movement penalties, infected stealth awareness, and
  noise-driven investigation;
- deterministic persisted weather plans, two-day radio forecasts, and
  contaminated-precipitation exposure;
- natural-spawn depth restrictions for skeleton-family mobs and creepers;
- bounded daylight-capable surface zombies with separate urban and wilderness
  population tiers;
- pursuit-horde handoff into operational settlement sieges;
- one-time stocking of selected world-generated Handcrafted storage blocks;
- packaged quest defaults, loot, world-generation data, recipes, and in-game
  Patchouli documentation.

Rotwire deliberately does not own:

- Lost Cities terrain and building generation;
- The Hordes' infection model or infected-player conversion;
- FTB Quests' quest graph, team progress store, or quest-book UI;
- PointBlank gun mechanics;
- Waystones travel mechanics;
- Tough As Nails survival simulation;
- Handcrafted block implementation;
- Patchouli book rendering.

That boundary is the core design decision: Rotwire is the orchestration
layer, not a replacement for the modpack.

## 2. Layer model

```mermaid
flowchart TB
    P["Players and server operators"]
    UI["Client presentation: screens, renderers, fog, assets"]
    AD["Adapters: NeoForge events, FTB hooks, network payloads"]
    DOM["Domain services: encounters, radio network, deliveries, entities"]
    STATE["State: SavedData, block-entity NBT, entity persistent data"]
    DATA["Data packs and resource packs"]
    EXT["External mods and Minecraft/NeoForge APIs"]

    P --> UI
    P --> AD
    UI <--> AD
    AD --> DOM
    DOM --> STATE
    DOM --> DATA
    AD --> EXT
    DOM --> EXT
    DATA --> EXT
```

The layers are conventions rather than separate build modules:

- **Presentation** is under `client/` plus `assets/`. It is safe to load only
  on the physical client.
- **Adapters** translate framework events or packets into domain calls. Event
  classes should remain thin.
- **Domain services** implement rules and state transitions independent of the
  event that triggered them.
- **State objects** serialize durable decisions. They should contain data and
  invariants, while orchestration remains in managers.
- **Resources** express content and integration declaratively.
- **External APIs** are explicit dependencies and compatibility boundaries.

## 3. Bootstrap and lifecycle

`Rotwire` is the composition root. NeoForge creates it because it is annotated
with `@Mod("rotwire")`. Its constructor wires the system in this order:

1. Register blocks, block entity types, items, and entity types on the mod event
   bus.
2. Attach creative-tab population, entity attributes, and network payload
   registration to the mod event bus.
3. Build and register the encounter, radio, city-operations, settlement,
   mob-spawning, survival, and weather server configs plus the horde-atmosphere client
   config.
4. Install the bundled FTB Quests defaults if the target quest directory is
   absent or empty.
5. Register FTB Quests custom task and reward callbacks.
6. Request the Lost Cities API during common setup using inter-mod
   communication.
7. Attach gameplay listeners to the NeoForge event bus: encounter ticks and
   deaths, ambient city/wilderness surface spawning, natural-spawn
   restrictions, container interactions, Handcrafted placement, horde state
   sync, delivery and settlement upkeep ticks, stealth/attention signals,
   encumbrance updates, and server-stop cleanup.

### The two event buses

Confusing the buses is a common NeoForge maintenance error.

| Bus | Used for | Rotwire examples |
|---|---|---|
| Mod event bus | Registration and lifecycle tied to mod loading | deferred registries, entity attributes, payload handlers, common/client setup |
| NeoForge event bus | Runtime game events | server ticks, living deaths, block interaction/placement, login/logout, sound and weather events |

`ClientModEvents` uses an automatic client-only event-bus subscriber. During
client setup it adds logout cleanup to the runtime NeoForge bus.
Server classes must not directly initialize client-only Minecraft classes.

### Static lifecycle state

The following transient static families are lifecycle-sensitive:

- `EncounterManager.ticksUntilUpdate` throttles encounter scans.
- `DeliveryManager.ticksUntilUpdate` throttles courier notifications and is
  reset on server stop.
- `LocalHordeManager.ticksUntilUpdate` throttles pursuit updates and is reset
  on server stop; durable pressure and pursuit state remains in `SavedData`.
- `EncumbranceManager`, `AwarenessManager`, `CoordinatedHostileAi`, and
  `SurvivalStatusSync` keep only recalculation caches, suspicion/alert timers,
  transient intent/action state, path budgets, and packet deduplication state.
  All are cleared on logout or server stop as appropriate.

Static state must never become the only copy of gameplay progress. The durable
copies are described below.

## 4. Server/client authority

Minecraft may run a logical server and logical client in one process, but they
remain separate authority domains.

| Concern | Authority | Client role |
|---|---|---|
| Encounter selection and phase | Server | Receives normal entity/world updates and messages |
| Encounter spawns and death credit | Server | Renders entities |
| Radio calibration | Server block entity | Renders block; interaction response is server-driven |
| Quest accept/turn-in | Server FTB callback | Displays FTB book/button |
| City status snapshot | Server city-zone service | Renders the radio-linked compact drawer in the FTB Quests screen |
| Courier contents, timer, mailbox | Server `SavedData` | Shows messages and choice screen |
| Courier choice | Server validates delivery, ownership, readiness, index, and radio range | Sends requested index |
| Infection medicine | Server | Plays ordinary item/effect presentation |
| City pressure and pursuit hordes | Rotwire server `SavedData` | Renders ordinary world entities and messages |
| Weight, quiet state, suspicion, attention radii | Server survival services | Renders the latest compact HUD snapshot |
| Settlement horde advisory and siege state | Rotwire server settlement services | Receives messages and existing menu state |
| Weather schedule and exposure | Rotwire server weather services | Renders the radio forecast and warning vignette |

The courier choice path is the clearest security example. The client receives a
delivery UUID and display item IDs, then sends a selected index. The server does
not trust the screen: it rechecks the UUID, owner, readiness, delivery kind,
index bounds, and proximity to a calibrated transmitter before mutating state.

## 5. State ownership and persistence

### 5.1 Encounter world state

`EncounterSavedData` is stored in the Overworld data storage under
`rotwire_building_encounters`. Using the Overworld store provides one
server-wide map even though keys include their dimension.

The map key is `BuildingKey`:

```text
dimension resource id + root chunk X + root chunk Z
```

The value is `BuildingEncounter`:

```text
building id
boss-selected decision
target kill count
spawn mode (`INSTANT` or `WAVE`)
current phase
regular death count
successful initial regular spawn count
whether initial population was attempted
boss UUID, if activated
boss-ready game time
```

Selection is materialized once per physical building. The world seed, dimension
and root chunk coordinate make the initial roll deterministic, but the result
is also persisted. Changing encounter chances or kill ranges affects only
buildings that have not yet been materialized.

Malformed individual saved entries are skipped so one damaged record does not
invalidate all encounter data. `BuildingEncounter` writes version `2`.
Version-1 records have no spawn-mode fields and load as `WAVE`, preserving
their original behavior.

### 5.2 Encounter entity markers

Spawned encounter mobs receive an entity persistent-data compound named
`rotwireEncounter`. It contains the serialized building key and a role of
`regular` or `boss`. This marker:

- lets loaded-entity queries count only mobs belonging to this building;
- lets the death event credit the correct encounter;
- survives entity serialization and chunk unload/reload.

It is not a replacement for `EncounterSavedData`. Entity markers answer "which
encounter does this mob belong to?" while saved data answers "what is the
building's durable phase and progress?"

### 5.3 Courier world state

`DeliverySavedData` is stored in the Overworld data storage under
`rotwire_radio_deliveries`. It contains a server-wide list of per-player
`RadioDelivery` records. Each record persists:

- unique delivery UUID;
- owner UUID;
- originating FTB reward id;
- manifest name and category;
- order and ready game times;
- delivery kind (`ITEMS` or `CHOICE`);
- the already-rolled `ItemStack` list;
- whether the ready notification was sent.

The manifest is rolled at reward claim time. Persisting the resulting stacks is
intentional: restarting the server or editing a loot table cannot reroll an
earned shipment. Timers use Overworld game time, so real time while the server
is stopped does not advance deliveries.

Malformed individual deliveries are logged and skipped. Empty deliveries are
also not reloaded. Changes to item IDs, components, NBT keys, or delivery kinds
therefore need save-compatibility consideration.

### 5.4 Radio block state

Each Radio Transmitter owns a `RadioTransmitterBlockEntity`. It persists its
`ready_at` game-time value, whether its city survey completed, and its optional
`CityZoneKey`. A sheltered radio additionally persists a camp UUID, owner UUID,
sanitized installed-module bitmask, and twenty-seven cache slots. Placement or
first load without state starts calibration at `current game time + configured
calibration ticks` and starts a paced city survey. The radio connects only when
both are complete. Moving the block creates a new block entity and therefore
recalibrates and surveys again, while block removal drops module and cache
contents before the old identity disappears.

### 5.5 City-zone world state

`CityZoneSavedData` is stored server-wide under `rotwire_city_zones`. It
persists connected Lost Cities footprints (or stable capped fallback sectors),
unique cleared `BuildingKey` sets, FTB city-operation bindings, and clears that
occurred before a radio mapped their city.

When a survey registers, existing `CLEARED` records in
`EncounterSavedData` are imported as a save-compatible migration path. This
lets pre-city-operation worlds retain legitimate encounter progress.

Danger derives from the cleared-key set rather than a mutable counter. The
default progression is one level per five clears up to level 12. An entity's
highest applied danger is also stored in its persistent data, while a named
permanent maximum-health modifier makes the upgrade survive unloading and
prevents leaving a city from weakening it.

Ambient surface zombies do not use this saved-data layer. A throttled server
tick classifies players through Lost Cities chunk metadata. City players
retain the existing street-only population, while players outside city chunks
receive a separate wilderness roll with one-sixth the default city chance and
a smaller independent cap. Both paths sample loaded surface positions, bypass
darkness so they work in daylight, and enforce horizontal player distance and
population caps. At night, each path applies its configured chance multiplier
(three by default) before clamping the roll chance to 1.0. City candidates
require open sky, while wilderness terrain beneath foliage remains eligible.
Spawned zombies carry only an origin marker used for the appropriate transient
cap and otherwise use ordinary mob despawning. Vanilla zombie placement is
never replaced or rejected, so natural underground spawning remains intact.

#### Local horde state

`LocalHordeSavedData` is stored server-wide under `rotwire_local_hordes`. Its
city-keyed pressure entries persist the current value, lazy-decay timestamp,
cooldown, and active controller ID. Logical hordes persist their source city,
target player, last known and anchor positions, remaining strength, pursuit or
search state, settlement candidate, and materialization epoch. The epoch is
copied to physical members and is the authority used to reject stale unloaded
projections after rematerialization.

### 5.6 Settlement world state

`SettlementSavedData` is stored server-wide under `rotwire_settlements` and is
keyed by `CityZoneKey`. A complete, mapped Camp Radio creates the one primary
settlement for that city; the primary owner names it through the Camp Hub. Any
later mapped camp radio is persisted as a relay of that same record.

Each settlement persists its UUID, city zone, name, fixed primary camp UUID and
position, civilian and guard population, last observed ration and supplying
container totals, city-wide upgrade bitmask, siege state/timing, and the
last known state of every radio. Radio state includes its primary/relay role,
position, campsite center/radius, active/connected state, installed local module
mask, destruction status, and update time. Destroying a primary radio marks it
destroyed without silently choosing a new one, preserving the stable
fast-travel destination and siege target.

The Camp Hub is a deliberate settlement upgrade, not an implicit property of a
primary radio. When installed by the primary owner, it enables a physical,
container-backed city stockpile. Active camp containers are scanned through
vanilla inventories or the NeoForge item-handler capability; their nutrition
total and prepared partial-food portions are persisted for the UI while the
containers retain unconsumed food. `SettlementManager` processes daily
per-population hunger-point consumption from the Overworld clock and persists
the last processed day to prevent double charging after a restart. The same
20-tick settlement tick advances warning/active/recovery state after an
arriving local horde commits to the camp, spawns only in loaded camp-adjacent
chunks, and makes physical stockpile raids. CALM settlements no longer create
interval deadlines.

`SettlementTravelManager` discovers same-dimension operational settlements
from the server-wide store. Any active connected primary or relay radio may be
used to depart, while the destination is always the other settlement's fixed
primary radio. The client submits only that settlement's UUID; the server
revalidates both endpoints and population, finds a collision-free arrival,
withdraws the distance-scaled nutrition cost from physical source-camp stores,
and only then teleports the player. Pending departures are transient and cancel
on damage, logout, loss of radio range, siege warning, or camp deactivation.

### 5.7 Weather schedule state

`WeatherScheduleSavedData` is stored server-wide under
`rotwire_weather_schedule`. It keeps deterministic plans around the rolling
today/tomorrow forecast so a restart or reload cannot silently change a radio
report. Plans record day, weather type, and the event start/end tick. A
permission-gated test override is stored in the same file with its start and
expiry game time; it changes the active condition without mutating those plans.

Exposure timers are deliberately transient. The server rebuilds them from the
current contaminated plan and whether precipitation reaches each player.
Reaching shelter discards the timer instead of persisting partial exposure.

### 5.8 Brute and normal entity state

The Brute relies on ordinary Minecraft entity persistence for health, target,
position, and the encounter marker. Its boss-bar participant sets and tracking
sets are in-memory presentation state; they are rebuilt from interaction and
tracking and cleared on death/removal.

### 5.9 Transient client state

`CityStatusClient` likewise holds only the latest radio status snapshot. It is
shown only while the FTB Quests screen is open, starts collapsed as a compact
right-edge drawer, and is cleared when that screen closes. City progress itself
remains server-authoritative in `CityZoneSavedData`.

`WeatherForecastClient` and `WeatherExposureClient` hold only the last compact
server snapshots. The first renders the radio `WX` drawer; the second fades a
screen-edge warning without calculating exposure or damage locally.

`SurvivalStatusClient` holds only the latest server HUD snapshot, including
the server's tier thresholds and movement penalties used by the inventory
indicator tooltip.
`AwarenessManager` suspicion and alert memory, `AttentionManager`
investigations, and `EncumbranceManager` weight snapshots are intentionally
transient and are recalculated from loaded entities, inventory, and external
mod state. No new world-persistent format is introduced.

## 6. Runtime flows

### 6.1 Encounter discovery and progression

```mermaid
sequenceDiagram
    participant Tick as Server tick event
    participant EM as EncounterManager
    participant LC as LostCities resolver/API
    participant SD as EncounterSavedData
    participant SP as EncounterSpawner
    participant Mob as Marked encounter mob

    Tick->>EM: post-tick (proximity scan throttled)
    EM->>LC: resolve nearest building within activation radius
    LC-->>EM: BuildingDescriptor
    EM->>SD: get or create by BuildingKey
    alt first discovery
        EM->>EM: deterministic EncounterSelection
        EM->>SD: persist SAFE, REGULAR_WAVE, or boss-only BOSS_PENDING
    end
    alt non-haunted large building selected for boss
        EM->>SP: spawn Brute on initial proximity activation
        SP->>Mob: attach building/BOSS marker
        EM->>SD: BOSS_ACTIVE + boss UUID
    else instant population below target
        EM->>SP: place all missing initial regulars
        SP->>Mob: normal spawn initialization + persistence
        SP->>Mob: attach building/REGULAR marker
    else wave below target
        EM->>SP: spawn regular if below active cap
        SP->>Mob: attach building/REGULAR marker
    else target reached and boss selected
        EM->>SD: BOSS_PENDING + ready game time
        EM->>SP: spawn Brute after warning delay
        SP->>Mob: attach building/BOSS marker
        EM->>SD: BOSS_ACTIVE + boss UUID
    else target reached, no boss, no loaded regulars
        EM->>SD: CLEARED
    end
```

Detailed rules:

1. Every activation-scan interval, each living non-spectator player resolves
   the nearest physical building within the configured radius. Selecting only
   the nearest avoids mass activation in dense cities. Multi-building chunks
   normalize to their root so players near different member chunks share one
   encounter.
2. Excluded building IDs are ignored before materialization. If a building was
   already persisted, its persisted ID is used for the exclusion check.
3. First materialization deterministically chooses safe/haunted, optional boss,
   and inclusive kill target, and snapshots the configured spawn mode. The
   large-building boss chance applies independently of the haunted roll when
   the footprint spans multiple chunks. A selected non-haunted large building
   starts directly in `BOSS_PENDING`; a 1x1 building can select a boss only
   when haunted.
4. `INSTANT` attempts the entire target population once, persists successful
   spawn progress, retries only missing placements, and never replaces a
   successfully spawned member. These mobs require persistence.
5. `WAVE` maintains at most `maxActiveRegularMobs` loaded marked mobs and
   replaces them until the kill target.
6. Near-player spawn search uses the configured distance annulus. Proximity
   activation and instant population can instead sample interior floor bands,
   rotating the initial population across them. The roof band is excluded and
   every candidate requires an interior ceiling, plus minimum player distance,
   loaded area, world border, solid support, empty fluid, collision-free
   bounds, and obstruction rules.
7. A regular death increments progress only when the dead entity carries the
   correct marker.
8. At the target, infected boss buildings enter `BOSS_PENDING` immediately
   even if surviving regular mobs remain. Non-boss buildings wait for all
   loaded marked regulars to be gone before clearing.
9. An infected pending boss is spawned after the warning time. A boss-only
   non-haunted building instead attempts its Brute immediately on first
   proximity activation. If a correctly marked Brute already exists, it is
   adopted. A missing boss during `BOSS_ACTIVE` is treated as unloaded, not as
   permission to duplicate it.
10. A marked boss death uses the same centralized finished transition as a
   regular encounter. It clears the building even if a marked regular remains,
   then offers that unique building key to its mapped city zone. Cleared and
   safe states are terminal.

Container locking is interaction-driven rather than a separate tick:

- only `RandomizableContainerBlockEntity` instances are considered;
- player and container must both be inside the same resolved building;
- excluded buildings are ignored;
- interaction materializes an undiscovered encounter if necessary;
- `REGULAR_WAVE`, `BOSS_PENDING`, and `BOSS_ACTIVE` cancel the interaction;
- `SAFE` and `CLEARED` allow it.

### 6.2 City survey, progression, and infected scaling

During calibration, each loaded radio inspects a bounded number of candidate
chunks per tick. Cardinally connected city chunks form the persisted exact
footprint by default. A configurable hard cap switches extremely large city
profiles to a stable sector key.

When the centralized encounter-finished transition records a new building:

1. the matching zone adds its `BuildingKey` once;
2. danger is recomputed from the unique cleared count;
3. a level increase reapplies the highest applicable danger to loaded tagged
   infected in the footprint plus its influence perimeter;
4. unloaded infected receive the same check through the entity-load event;
5. the stored entity danger is never reduced when it leaves the zone.

Overlapping influence uses the highest level. The
`rotwire:city_scaled_infected` entity-type tag includes the Brute and is the
data-pack extension point for other infected.

### 6.3 Radio quest acceptance and atomic turn-in

```mermaid
sequenceDiagram
    participant Player
    participant FTB as FTB Quests custom task
    participant FI as FTBQuestsIntegration
    participant RN as RadioNetwork
    participant RS as RadioSubmission
    participant Inv as Player inventory/team progress

    Player->>FTB: press Accept or Transmit
    FTB->>FI: CustomTaskEvent callback
    FI->>RN: find calibrated transmitter in range
    alt no connected transmitter
        FI-->>Player: out-of-range message
    else accept task
        FI->>FTB: set accept progress complete
    else completion task
        FI->>RS: validate quest and submissions
        RS->>FTB: verify every required non-optional objective
        RS->>Inv: plan all tagged item allocations
        alt anything missing
            RS-->>Player: failure; consume nothing
        else all available
            RS->>Inv: shrink planned slots and add task progress
            RS->>FTB: complete final custom task
        end
    end
```

The radio proximity scan examines a configured cube around the player, applies
a spherical distance limit, skips unloaded positions, checks the registered
block, then asks its block entity whether calibration has completed.

Atomic item submission uses a two-phase algorithm. It first models remaining
counts per inventory slot and allocates all tagged `ItemTask` requirements
without mutation. Only if every requirement can be satisfied does it shrink
real stacks and update FTB team progress. This prevents partial loss on a
failed turn-in.

### 6.4 Reward claim, courier wait, and collection

1. FTB Quests fires `CustomRewardEvent` for a tagged custom reward.
2. `FTBQuestsIntegration` extracts the manifest suffix, category, delivery kind,
   and optional choice count.
3. `DeliveryManager` rolls `rotwire:quest_delivery/<manifest>` using a chest
   loot context at the player, including player luck.
4. Standard deliveries save all generated stacks. Choice deliveries reroll the
   manifest up to `optionCount * 8` times to collect distinct item/component
   combinations.
5. The delivery is persisted with a ready time calculated from its category.
6. Once per second, the manager marks ready online-player deliveries as
   notified and sends a message. Offline owners are notified after they are
   online and a later update runs.
7. Interacting with a calibrated transmitter first inserts all ready standard
   deliveries. An owned Quartermaster Cache receives items before the player
   inventory; remainders that fit neither destination stay persisted.
8. If a ready choice exists, the server sends its UUID and item IDs to the
   client and stops before opening the quest book.
9. The choice screen sends the selected index. The server validates all
   conditions, converts the delivery to a one-stack standard delivery, then
   runs normal collection.
10. If no choice screen opens, the transmitter reports mailbox status and
    opens the standard FTB quest book.

### 6.5 Camp establishment and module use

1. The radio's server tick or an interaction searches for a complete Rotwire
   Tarp or supported SimplyTents structure at the transmitter position.
2. The first successful shelter check assigns a camp UUID while placement
   records the owner UUID.
3. Interacting with an established camp opens `CampRadioMenu`; once per second
   it synchronizes the authoritative shelter checklist and network state.
4. Using a camp module item asks the block entity to verify owner, active
   campsite, connected radio, and absence of that module before consuming the
   item. A Camp Hub Module uses the same checks at the fixed primary radio and
   unlocks the shared city ration stockpile.
5. Storage opens a persistent 3x9 item handler. Workshop repair verifies a
   damaged main-hand item and Field Repair Kit before applying quarter-maximum
   repair. Operations telemetry is populated only while both camp and radio
   remain online.
6. The Operations Relay broadens radio lookup to the active campsite radius;
   ordinary transmitters continue using the configured interaction radius.
7. The Camp Hub periodically totals food nutrition in every active campsite
   container linked to the city. A settlement tick spends the configured hunger
   points per civilian/guard at each day boundary without wasting excess food
   nutrition from a whole item.
8. Dismantling the radio drops all cached stacks and installed module items.

### 6.6 Local pressure, pursuit, and siege handoff

```mermaid
flowchart LR
    N["Weather-adjusted attention event"] --> P["Short-lived city combat pressure"]
    D["Mapped city danger"] --> P
    P -->|"threshold"| H["Logical pursuit horde"]
    H --> M["Loaded-area zombie projection"]
    S["Sight or fresh noise"] --> H
    Q["Quiet, unseen time"] --> X["Search last known position"]
    H --> Q
    H -->|"controller reaches camp perimeter"| W["Settlement WARNING"]
    W --> A["Existing ACTIVE siege"]
```

`AttentionManager` forwards its effective range after weather masking. Only a
mapped city containing the source position receives pressure; the broader
infected-health influence perimeter is not used. `LocalHordeSavedData` lazily
applies rapid quiet decay and creates at most one logical horde per city when
concentrated noise crosses the threshold.

`LocalHordeManager` projects the controller into real zombies only in loaded,
entity-ticking chunks. Sight or a later attention event refreshes confidence.
Quiet time moves the group to a bounded last-known-position search and then
dispersal. A materialization epoch rejects older unloaded members after the
logical group has been projected elsewhere, avoiding duplicate hordes without
force-loading their old chunks.

Entering a camp capture radius selects an operational settlement candidate but
does not alter siege state. The controller anchor must enter the advisory and
warning radii. At the warning radius, loaded members receive the existing
settlement and assault tags, the logical horde resolves into cooldown, and the
normal warning/active/recovery lifecycle takes ownership. CALM settlements no
longer schedule an interval attack.

### 6.7 Handcrafted storage stocking

Selected Handcrafted containers do not carry vanilla loot-table metadata, so
Rotwire fills them lazily on first server-side interaction:

1. A player-placed selected storage block is marked
   `rotwire_handcrafted_storage_player_placed` on its block entity.
2. On right-click, selected storage IDs are intercepted before encounter
   container locking.
3. Player-placed or already-stocked containers are left unchanged.
4. Other selected containers are filled from
   `rotwire:chests/handcrafted_storage`, the vanilla loot criterion is
   triggered, and the block entity is marked
   `rotwire_handcrafted_storage_stocked`.
5. The event is then considered handled by this service; encounter locking does
   not apply to these Handcrafted containers.

This ordering is deliberate and should be revisited explicitly if handcrafted
storage is ever intended to respect haunted-building locks.

### 6.8 Infection medicine

Both medicines subclass `PotionItem`, so Minecraft owns consumption animation,
stack use, and the returned bottle behavior.

- **Infection Cure** refuses use when the player is not currently infected.
  On successful server consumption it calls The Hordes infection capability's
  native progression bookkeeping, removes the infected effect, sends The
  Hordes' cure tracking message, and displays status.
- **Antiviral Suppressant** preserves the current infection amplifier and
  presentation flags, adds five minutes to the current stage up to ten minutes
  remaining, and grants five minutes of The Hordes immunity. If not currently
  infected, it still grants immunity.

Direct imports from The Hordes and Atlas Lib make this a compile-time
compatibility hotspot even though those artifacts are not published
transitively by Rotwire.

### 6.9 Encumbrance, stealth, and attention

```mermaid
flowchart LR
    I["Inventory, armor, offhand"] --> W["EncumbranceManager"]
    TB["Traveler's Backpack attachment/components"] --> W
    W --> M["Movement-speed modifier"]
    W --> Q["Light + crouched + no recent loud action"]
    Q --> A["Progressive view-cone suspicion"]
    LH["Local horde marker"] --> B["Bypass quiet-target suppression"]
    G["PointBlank resolved fire sound"] --> N["Attention radius"]
    D["Melee / durable block break"] --> N
    N --> Z["Coordinated INVESTIGATE intent"]
    LH --> C["Coordinated HUNT intent"]
    Z --> C["Single movement/action owner"]
    A --> P["Survival status payload"]
    W --> P
```

The server recalculates weight and owns the movement modifier. A quiet player
is protected only from automatic target promotion; line of sight inside an
infected's view cone accumulates suspicion, and close sight detects
immediately. Existing targets receive configured memory. Local pursuit-horde
members bypass this filter and remain controlled by Rotwire's durable horde
controller. Legacy The Hordes-spawned mobs retain their native target handling
for compatibility, although its calendar event is disabled by Rotwire.

PointBlank shots are recognized from the resolved server sound and active
attachment set. Suppressed fire uses a 12-block direct investigation and
unsuppressed fire defaults to 96 blocks. Melee uses its own bounded range;
durable block breaking is capped at four blocks, and block placement creates no
Rotwire attention cue. Each sound submits an `INVESTIGATE` intent instead
of directly replacing navigation or creating a global marker.

`CoordinatedHostileAi` gives entity types in
`rotwire:coordinated_hostiles` one intent/action state. `HUNT` outranks
`ASSAULT`, which outranks `INVESTIGATE`; `IDLE` releases the entity to its
ordinary goals. `CoordinatedHostileGoal` is the only Rotwire movement owner
while an intent is active. It divides remote objectives into bounded route
segments, uses a per-level path-calculation budget with a fair FIFO wait queue,
staggers survivor scans and route retries, remembers already-known targets
without new entity scans, and
owns progressive breach state. A returned Minecraft `Path` is inspected with
`canReach()`: a partial path remains useful movement, but reaching its dead-end
records a route failure instead of being reported as success. Repeated route
failures or a genuinely stuck navigation state trigger the guarded failure
process and bounded direct-line and forward collision-corridor search. A
completed reachable segment is not a route failure, and there is no radial
fallback that selects unrelated nearby blocks. Any coordinated infected hunting
a survivor or non-creative player may breach a tagged local defense such as a
fence or gate. After either shared evidence from distinct blocked infected or
four persistent failures from one infected, the same target-scoped group may
open the guarded all-solid-block structural lane. The target anchor is snapped
to an eight-block grid so a moving player does not fracture group memory.
Building-encounter and local-horde mobs can breach by default; ambient mobs
cannot. On coordinated
entities, the compatibility adapter removes ZombieTactics mining and
marker-movement goals so the two systems never own `MOVE` simultaneously. It
also disables ZombieTactics' global collision-climbing boost, preventing a
blocked stack from continually forcing vertical velocity outside Rotwire's
route and breach state machine.

`SiegeCoordinationManager` holds one transient tactical group per siege camp or
player/survivor target anchor. Members share the last known target, recent
failure reports from distinct infected, and one structural breach lane, while retaining individual local
paths because their origins and collisions differ. A successful route
withdraws that infected's report, and stale reports expire. Only a blocked
scout may select an exposed solid block immediately ahead and closer to the
objective after the shared or persistent-individual threshold. Before joining
or continuing a breach against a survivor or player, each infected spends a
budgeted route check and abandons the breach
as soon as a fresh full path exists. At most two nearby infected add progress
per tick. Destroying one block broadcasts an opening revision, cancels stale
neighboring breach targets, and suspends the lane while participants immediately
repath. A valid path completes the plan; only renewed collective failures from
the same participants advance the fixed horizontal one-by-two corridor. Blocks
with one-block collision height and clear headroom are treated as walkable
steps, not structural targets. Hardness controls duration, progress is retained
for a configurable 10 seconds before unattended decay begins, and the lane is
capped by depth, camp distance, and ground
level. Fluids, block entities, negative-hardness blocks, and
`rotwire:siege_unbreakable` are never selected.

Blocked groups below the normal camp breach floor may instead select a local
upward terrain-escape ramp. Each step rises as it advances, the normal
structural depth remains the limit, and only infected within eight blocks share
the ramp. This permits ditch escape without enabling level or downward tunnels
or diverting the entire horde.

The destroyed position also becomes a transient group gateway when a
mob-sized block-collision box can stand on its approach, passage, and camp-facing
exit. Direction is selected from all four cardinal orientations rather than
assumed from fence geometry. Exterior infected path to the approach and receive
short direct steering through the gap, preventing exact-target partial paths
from carrying the group past a valid entrance. Transient zombie occupancy is
ignored when caching this geometry. Distant siege mobs retain the
fixed `ASSAULT` objective; they adopt a shared moving survivor only within the
bounded survivor-scan radius, avoiding horde-wide remote repaths.

All survivor movement modes share a one-path-per-level-tick budget. Rally and
safety returns rotate through feet-level camp approaches, calculate one bounded
segment per attempt, accept partial movement, and apply failure backoff. This
prevents unreachable camp geometry from multiplying eight long path searches
per survivor on every tick.

Armed survivors retain close contact through temporary line-of-sight loss but
still require a clear firearm ray to shoot. Their combat goal maintains a
weapon-specific minimum distance and samples a small, staggered set of nearby
firing positions; only the chosen position requests a navigation path. Firearm
range bounds target acquisition and guards hold rather than chase targets that
move beyond it.

### 6.10 Weather scheduling, forecast, and exposure

At a throttled server tick, `WeatherManager` loads or generates the Overworld
plan and applies its current rain/thunder state. Generation is deterministic
from world seed and day, but the result is persisted because neighboring plans
and safety rules affect the outcome. Serene Seasons supplies only the current
season used to weight choices.

Opening a calibrated Radio Transmitter sends today and tomorrow in one
server-to-client snapshot. An active operator override adds its condition and
expiry, allowing the client to label it explicitly while retaining the
underlying forecasts. During contaminated precipitation, the server checks
whether rain reaches each survival player every five ticks. Direct exposure
starts a short grace timer, then the server applies the custom damage type at
the configured interval. A separate compact snapshot drives the green warning
or harmful red-orange vignette; no timing bar or client damage logic is
present.

## 7. External dependency map

### 7.1 Required runtime mods

| Dependency | Metadata relationship | Java relationship | Resource relationship | Rotwire feature |
|---|---|---|---|---|
| Minecraft 1.21.1 | required | foundational API | all standard resources | entire mod |
| NeoForge 21.1.235+ | required | loader, events, config, networking, registries, `SavedData` | generated mod metadata | entire mod |
| Lost Cities 1.21-8.3.10+ | required, load after | compiled API + IMC | `lostcities`, `lcmt`, and `rotwire` Lost Cities JSON | building resolution, encounters, furnished generation |
| Handcrafted 4.0.3 to <4.1 | required, load after | registry lookup by string only | palette block IDs and selected storage IDs | generated furniture and storage loot |
| Patchouli 1.21.1-93+ | required, load after | no direct Java API | `assets/rotwire/patchouli_books` and a starter book stack | Survivor's Field Manual |
| PointBlank 2.2.0+ | required, load after | direct gun, sound-feature, and attachment API | recipes, quest icons/objectives, loot, manual | firearms progression and shot attention |
| Tough As Nails 10.1.0.13+ | required, load after | no direct Java API | starter loot, delivery loot, manual | survival progression |
| The Hordes 1.6.3c to <1.7 | required, load after | direct event config, infection capability, effect, and packet imports | manual and loot context | calendar-event suppression and infection medicine |
| Waystones 21.1.36+ | required, load after | no direct Java API | recipe overrides, advancement overrides, loot, manual | travel progression |
| FTB Quests 2101.1.27 to <2102 | required, load after | direct tasks, rewards, events, open-book message | bundled SNBT, theme/lang assets | Survivor Network and courier |

### 7.2 Optional and incompatible mods

| Dependency | Relationship | Effect |
|---|---|---|
| Lost Cities Modern Tweaks 2.0.7 to <2.1 | optional, load after | Rotwire supplies targeted `lcmt:` overrides and decorated copies of tower floor parts. Without it, those resources are simply unused. |
| Traveler's Backpack 10.1.36 to <10.2 | optional, load after | Equipped and stored backpack contents, tools, upgrades, and fluids contribute to weight. The integration class is loaded only when present. |
| SimplyTents 4.6+ | optional, load after | Tunnel, Wall, Canopy, Zip-Up, Duo, Large, Tipi, and Yurt structures become rested-camp and Camp Radio shelters; selected recipes appear in the Field Manual. |
| ZombieTactics 1.3.3 to <1.4 | optional, load after | Automatic markers and competing mining/marker movement goals are suppressed; its global collision-climbing boost is disabled while Rotwire owns coordinated movement. |
| Serene Seasons 10.1.0.3 | optional, load after | The current season adjusts Rotwire's daily weather weights. Disable its independent weather-frequency changes while Rotwire scheduling is enabled. |
| Lost Souls | incompatible, any version | Both mods manage Lost Cities building encounters, so metadata prevents a conflicting installation. |

### 7.3 Runtime libraries supplied by dependencies

The development runtime pins Resourceful Lib, GeckoLib, GML, GlitchCore, Atlas
Lib, and Balm because required mods need them. They are `localRuntime`, not
Rotwire API dependencies. Atlas Lib is additionally `compileOnly` because The
Hordes' cure packet type implements its networking interface.

### 7.4 Gradle dependency scopes

| Scope | Meaning here |
|---|---|
| `implementation` | Rotwire compiles directly against the API and exposes the dependency on its compile/runtime classpath: Lost Cities and FTB Quests. |
| `compileOnly` | Needed to compile direct imports but expected from the modpack at runtime: The Hordes, Atlas Lib, PointBlank, Traveler's Backpack, and optional Serene Seasons. |
| `localRuntime` | Present in development/tests without becoming a transitive published dependency. |
| `testImplementation` | JUnit Jupiter test API and engine support. |

The generated NeoForge metadata is the actual player-facing installation
contract. Gradle scopes alone do not make a mod required at launch.

## 8. Failure containment and defensive behavior

The project already uses several useful failure-containment patterns:

- Lost Cities resolution returns `Optional.empty()` until the API is available
  or when a chunk is not a real building.
- Invalid configured encounter mob IDs are ignored and warned once.
- Spawn search is bounded by a configurable attempt count.
- Malformed individual encounter/delivery records do not discard the entire
  saved-data file.
- Empty/invalid courier manifests log an error and do not schedule an empty
  package.
- Atomic radio submission does not mutate inventory before all requirements
  are allocated.
- Client choice requests are fully revalidated server-side.
- Quest defaults preserve any non-empty existing quest directory.

Important remaining maintenance risks are cataloged in
[Development and maintenance](development-and-maintenance.md#known-risk-areas-and-design-debt).

## 9. Extension points

Prefer the smallest owning layer when adding behavior:

- Add encounter rules to the encounter domain, with events only adapting input.
- Add a new registry object through the appropriate `Mod*` deferred register.
- Add a new client presentation behind a client-only event or payload handler.
- Add a courier category in the enum, config, serialization, authoring docs,
  and tests together.
- Add a new quest contract through SNBT tags and a loot-table manifest; Java
  should change only if the protocol changes.
- Add ordinary loot, recipes, advancements, Patchouli pages, or Lost Cities
  content as resources.
- Add external-mod integration behind a small adapter package so API churn does
  not spread through the domain.
