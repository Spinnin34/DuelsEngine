# DuelsEngine

Sistema profesional de duelos para **Paper 1.21.4 / Java 21**.

Incluye:

- 🎮 **Modos**: `1v1`, `2v2` (ranked) y `Party` (casual, no afecta al ELO).
- 🏆 **ELO + Rangos**: al alcanzar **2000** ELO subes de rango y tu ELO vuelve a **100**
  en el rango siguiente (configurable en `config.yml`).
- 🤝 **Matchmaking** automático que empareja jugadores con ELO similar; el rango de
  búsqueda crece con el tiempo de espera.
- 🧰 **Kits**: predefinidos (cargados desde `kits/`), **Actual** (mantienes tu inventario)
  o **Espejo** (el inventario del retador se copia para los dos).
- 🏟️ **Arenas dinámicas**: puedes colocar y romper bloques durante el duelo y se
  **restauran** al terminar; selección aleatoria entre las disponibles.
- 👯 **Party** con invitaciones, líder y broadcast interno.
- 🎨 **UI moderna** con animación de marco (compatible con KarmancosUI como
  soft-dependency).
- ✨ **Cosméticos**: fuegos artificiales y partículas al ganar (extensible).
- 💾 **Persistencia robusta** con **HikariCP + Hibernate ORM** (SQLite por defecto,
  MySQL configurable).
- 🔌 **API pública** (`DuelsAPI`) y eventos Bukkit (`DuelStartEvent`, `DuelEndEvent`,
  `EloChangeEvent`).
- 🛡️ **Anti‑exploit**: snapshots de inventario y ubicación, anti‑drop fuera de combate,
  anti‑comando dentro del duelo, restauración automática al reconectar.

---

## Compilar

```powershell
mvn -B -DskipTests package
```

Genera `target/DuelsEngine-1.0.0.jar` listo para `plugins/`.

> El JAR pesa ~38 MB porque incluye Hibernate ORM + HikariCP + drivers SQLite/MySQL
> sombreados.

## Configuración

Al primer arranque se crean:

- `plugins/DuelsEngine/config.yml` — base de datos, matchmaking, ELO, arenas, party, kits.
- `plugins/DuelsEngine/messages.yml` — mensajes de chat (MiniMessage + códigos `&`).
- `plugins/DuelsEngine/kits/iron.yml` — kit demo.
- `plugins/DuelsEngine/arenas/` — define aquí tus arenas (`/duelsadmin arena …`).
- `plugins/DuelsEngine/duelsengine.db` — base SQLite (si `database.type: SQLITE`).

### Cambiar a MySQL

```yaml
database:
  type: MYSQL
  host: 127.0.0.1
  port: 3306
  name: duelsengine
  user: root
  password: "secreto"
  pool-size: 10
```

## Comandos

| Comando | Descripción |
|---|---|
| `/duel` | Abre el menú principal. |
| `/duel <jugador>` | Reta a un jugador a 1v1 con su inventario actual. |
| `/duel accept <jugador>` | Acepta una petición pendiente. |
| `/duel deny <jugador>` | Rechaza una petición. |
| `/duel queue <1v1\|2v2\|party>` | Entra a la cola de matchmaking. |
| `/duel leave` | Sal de la cola. |
| `/party create` | Crea tu party. |
| `/party invite <jugador>` | Invita a alguien. |
| `/party accept <líder>` | Acepta una invitación. |
| `/party leave` / `/party disband` / `/party list` | Gestión de party. |
| `/duelsadmin reload` | Recarga `config.yml`, `messages.yml`, kits y arenas. |
| `/duelsadmin arena create <id>` | Crea una arena vacía en tu mundo actual. |
| `/duelsadmin arena setpos <id> <pos1\|pos2>` | Define las dos esquinas de la zona de arena. |
| `/duelsadmin arena setspawn <id> <grupo1\|grupo2>` | Define el spawn de cada bando. También acepta `1`, `2`, `g1`, `g2`, `A` y `B`. |
| `/duelsadmin arena save <id>` | Guarda la arena en disco. |
| `/duelsadmin kit save <id>` | Guarda tu inventario actual como kit. |
| `/duelsadmin stats` | Muestra duelos activos y tamaño de cola. |

## Permisos

- `duelsengine.use` (default: true)
- `duelsengine.party` (default: true)
- `duelsengine.admin` (default: op) — incluye `reload`, `arena`, `kit`, `stats`.

## API

```java
DuelsAPI api = ((DuelsEngine) Bukkit.getPluginManager().getPlugin("DuelsEngine")).getAPI();

api.getProfile(player).thenAccept(profile -> {
    int elo = profile.getElo();
});

api.startDuel(DuelMode.ONE_V_ONE,
        List.of(uuidA), List.of(uuidB),
        KitType.PREDEFINED, api.getKit("iron"));
```

Eventos Bukkit disponibles:

- `p.duelsEngine.api.events.DuelStartEvent`
- `p.duelsEngine.api.events.DuelEndEvent`
- `p.duelsEngine.api.events.EloChangeEvent`

## KarmancosUI

`KarmancosUI` está declarada como **soft‑dependency**. Si está instalada, el plugin la
detecta y queda disponible para ampliar `Menu.java` delegando en sus widgets. Los
menús incluidos ya funcionan sin ella usando un framework propio inspirado en su API.

## Estructura de paquetes

```
p.duelsEngine
├── DuelsEngine.java          // Plugin principal
├── api/                      // DuelsAPI + eventos
├── arena/                    // Arena, ArenaManager, ArenaSnapshot (restauración de bloques)
├── commands/                 // /duel, /party, /duelsadmin
├── cosmetics/                // CosmeticsManager (fuegos al ganar)
├── database/                 // Hibernate + Hikari + entidades + repositorios
├── duel/                     // Duel, DuelManager, DuelMode, DuelState
├── elo/                      // EloCalculator, RankManager, Rank
├── kit/                      // Kit, KitManager, KitType (PREDEFINED/CURRENT/MIRROR)
├── listeners/                // DuelListener (anti-exploit, snapshots de bloques)
├── matchmaking/              // MatchmakingManager (ELO range expansivo)
├── party/                    // Party, PartyManager
├── ui/                       // Menu base + MainMenu, ModeFlowMenu, KitSelectorMenu, StatsMenu
└── util/                     // ItemBuilder, Messages, PlayerSnapshot
```

## Garantías anti‑bug

- **Snapshot inmutable** del jugador (inventario, armadura, offhand, salud, hambre,
  efectos, gamemode, exp, ubicación, max-health, fire-ticks) tomado **antes** de
  aplicar cualquier kit y **restaurado al final**, siempre.
- Si un jugador se desconecta durante un duelo, su snapshot se persiste en memoria y
  se restaura **al reconectar**.
- Bloques colocados/rotos durante el duelo se registran y se **revierten** al
  acabar; los items que dropearían los bloques están deshabilitados.
- Drops y XP en `PlayerDeathEvent` son **vaciados** (todo lo lleva el snapshot).
- Friendly‑fire **bloqueado**; daño cruzado entre duelos también.
- Comandos no permitidos durante el duelo (excepto `/duel*` y admin).
- Al apagar el servidor, todos los duelos en curso se **abortan limpiamente**.

