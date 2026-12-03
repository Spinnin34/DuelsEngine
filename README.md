# DuelsEngine

Sistema profesional de duelos para **Paper 1.21.4 / Java 21**.

Incluye:

- 🎮 **Modos**: `1v1`, `2v2` (ranked) y `Party` (casual, no afecta al ELO).
- 🏆 **ELO + Rangos permanentes**: cada **2000** puntos se añade un rango al ELO total.
  El progreso del rango puede volver a cero, pero un rango alcanzado nunca se pierde.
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
- 📚 **Historial persistente** de partidas en base de datos para `/duel history` y
  para la web de rankings.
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

### Cambiar a MySQL o MariaDB

```yaml
database:
  type: MARIADB
  host: 127.0.0.1
  port: 3306
  name: duelsengine
  user: root
  password: "secreto"
  ssl-mode: disable
  pool-size: 10
```

Los valores de ELO por defecto están pensados para progresar más rápido:

```yaml
duel:
  base-elo-change: 42
  elo-multiplier: 1.55
  min-elo-change: 8
  elo-loss-multiplier: 0.78
  max-elo-loss: 38
  min-elo-profit-margin: 8
  elo-kill-bonus: 6
  max-kill-elo-bonus: 24
```

### Migrar SQLite a MySQL

Antes de cambiar definitivamente a MySQL, puedes copiar los datos actuales de
`plugins/DuelsEngine/duelsengine.db` a la base MySQL configurada arriba.

1. Deja puestos `host`, `port`, `name`, `user` y `password` de MySQL en
   `config.yml`. El campo `type` puede seguir en `SQLITE` durante la migración.
2. Ejecuta:

```text
/duelsadmin migratemysql confirm
```

También funciona desde consola:

```text
duelsadmin migratemysql confirm
```

El comando crea las tablas MySQL si faltan y hace upsert de:

- `players`
- `player_kit_rank_stats`
- `duel_records`

No borra ni modifica el archivo SQLite. Cuando termine sin errores, cambia
`database.type` a `MYSQL` o `MARIADB` y reinicia el servidor.

## Servidor de duelos separado

El modo `transfer` instala el mismo plugin en dos servidores Paper y coordina el
handoff mediante una tabla de sesiones en MySQL. El lobby no crea una partida local:
primero persiste equipos, kit e inventarios, después traslada a todos. El nodo de
duelos espera a que lleguen todos antes de reclamar una arena. Al terminar o al
cancelarse por timeout, los jugadores vuelven al destino principal.

También cubre Práctica: se transportan el jugador, el kit y la dificultad, y el bot se
crea únicamente en el nodo `DUELS`.

Requisitos:

- Minecraft/Paper 1.20.5 o superior en ambos nodos (este proyecto compila para 1.21.4).
- La misma versión del jar, kits con los mismos IDs, el mismo mapa/mundos y arenas
  configuradas en el nodo `DUELS`. Copiar sólo los YAML de arenas no copia el mundo.
- `database.type: MYSQL`/`MARIADB` y las mismas credenciales en ambas instancias. SQLite local no sirve
  para coordinar dos procesos y el plugin bloquea el traslado si se intenta usar.
- Con `TRANSFER_PACKET`, los dos destinos deben ser direcciones públicas alcanzables por el
  cliente y aceptar conexiones Transfer (`accepts-transfers=true`).
- Con `PROXY_CONNECT`, registra `duels` y `lobby` en Velocity/Bungee y habilita el canal de
  compatibilidad Bungee en el proxy. Este método es el recomendado para backends del mismo proxy.

Configuración del servidor principal:

```yaml
transfer:
  enabled: true
  role: LOBBY
  method: TRANSFER_PACKET
  duels-target: { host: "31.211.189.107", port: 25510, server-name: "duels" }
  return-target: { host: "mc.abysscraft.live", port: 25565, server-name: "lobby" }
```

En el servidor de duelos usa la misma sección cambiando `role: DUELS`. No copies
`role: LOBBY` en ambos nodos: el segundo no procesaría las llegadas.
Para cambiar de backend dentro del mismo proxy, cambia `method: PROXY_CONNECT`; en ese modo se
usan `server-name` y los campos `host`/`port` quedan como alternativa para `TRANSFER_PACKET`.

Las sesiones tienen estados `WAITING`, `ACTIVE`, `COMPLETED` y `CANCELLED`. Esto evita dobles
inicios, no interpreta el salto entre servidores como derrota y permite devolver llegadas
parciales, sesiones caducadas o jugadores sin asignación. Los inventarios `CURRENT` y `MIRROR`
se transportan explícitamente, por lo que no dependen de compartir la carpeta `playerdata`.
Los kits `PREDEFINED` también transportan el loadout efectivo de cada jugador, incluidos sus
layouts personales, y el destino no los sobrescribe con una copia local diferente.
Cada jugador lleva además el UUID exacto de su sesión mediante la cookie nativa de Paper; el
nodo `DUELS` comprueba esa cookie, que el jugador pertenezca a los equipos y que la conexión haya
llegado mediante Transfer. Así una sesión vieja o un acceso directo no puede entrar en otra pelea.

El nodo `DUELS` publica además un heartbeat en `duel_transfer_nodes`. Antes de mover a nadie, el
lobby comprueba que el heartbeat sea reciente, que ambos jars tengan la misma versión, que el
mundo haya permitido cargar al menos una arena completa, que exista el kit seleccionado y que
`accepts-transfers=true` esté confirmado. `/duelsadmin stats` muestra este diagnóstico.

También puedes comprobar el protocolo público sin entrar con un jugador:

```text
python scripts/verify-transfer-endpoints.py
```

El comando termina con código `0` únicamente cuando ambos destinos comienzan el login Transfer.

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
| `/duelsadmin elo <jugador> <set\|add\|remove> <cantidad>` | Cambia manualmente el ELO global de un jugador. |
| `/duelsadmin migratemysql confirm` | Copia la base SQLite local a MySQL. |

`/duel history` carga ahora las últimas partidas desde `duel_records`, no desde
memoria. El historial se conserva tras reinicios y queda disponible para la web.

## Permisos

- `duelsengine.use` (default: true)
- `duelsengine.party` (default: true)
- `duelsengine.admin` (default: op) — incluye `reload`, `arena`, `kit`, `stats`, `elo`.

## API

```java
DuelsAPI api = ((DuelsEngine) Bukkit.getPluginManager().getPlugin("DuelsEngine")).getAPI();

api.getProfile(player).thenAccept(profile -> {
    int eloTotal = DuelsEngine.getInstance().getRankManager().totalElo(profile);
    int progresoDelRango = profile.getElo();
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

## Overlays web de duelos

Con KarmancosGen2.5 Fabric 2.8.4, DuelsEngine precarga cinco componentes HTML/CSS y cinco sonidos de duelo al completar el handshake del jugador, pero los mantiene invisibles/silenciosos hasta necesitarlos:

- **Roster lateral 1v1/2v2:** cabeza de Crafty, rol de compañero/rival, vida real y daño recibido acumulado.
- **Presentación superior:** retrato cuadrado con expansión bilateral, ELO, rango, victorias, winrate, modo y kit.
- **Resultado central:** victoria, derrota o empate con ELO actual, daño, eliminaciones y duración reales.
- **Búsqueda de partida:** estado, tiempo, rango de ELO, progreso del grupo y acción para cancelar.
- **Invitación de cola:** notificación inferior derecha de tres segundos con botones `JUGAR` y cerrar.

El roster se hidrata cinco veces por segundo sin reconstruir el DOM. Los componentes se ocultan de forma animada al terminar o abortar el duelo. La integración se configura en `integrations.duels-web-overlays` dentro de `config.yml`.

Los clientes compatibles escuchan sonido personalizado en las invitaciones de cola, en los últimos tres segundos de la cuenta atrás, al perder un compañero de dúos y durante el resultado. La animación ambiental del resultado dura 7,2 segundos y la tarjeta permanece visible 9 segundos.

El roster y la presentación de combate permanecen ocultos durante la cuenta atrás. Se activan un segundo después de que el duelo cambie a `FIGHTING`, sincronizados con el sonido local `duels_game_overlay`.

