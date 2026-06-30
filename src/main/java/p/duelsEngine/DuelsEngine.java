package p.duelsEngine;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import p.duelsEngine.api.DuelsAPI;
import p.duelsEngine.arena.ArenaManager;
import p.duelsEngine.commands.AdminCommand;
import p.duelsEngine.commands.DuelCommand;
import p.duelsEngine.commands.PartyCommand;
import p.duelsEngine.cosmetics.CosmeticsManager;
import p.duelsEngine.database.DatabaseManager;
import p.duelsEngine.database.ProfileRepository;
import p.duelsEngine.duel.DuelManager;
import p.duelsEngine.elo.RankManager;
import p.duelsEngine.kit.KitManager;
import p.duelsEngine.listeners.DuelListener;
import p.duelsEngine.listeners.JoinExperience;
import p.duelsEngine.matchmaking.MatchmakingManager;
import p.duelsEngine.party.PartyManager;
import p.duelsEngine.practice.PracticeCommand;
import p.duelsEngine.practice.PracticeManager;
import p.duelsEngine.ui.MenuListener;

import java.io.File;

public final class DuelsEngine extends JavaPlugin {

    private static DuelsEngine instance;

    private DatabaseManager database;
    private ProfileRepository profileRepository;
    private RankManager rankManager;
    private KitManager kitManager;
    private ArenaManager arenaManager;
    private DuelManager duelManager;
    private MatchmakingManager matchmakingManager;
    private PartyManager partyManager;
    private PracticeManager practiceManager;
    private CosmeticsManager cosmeticsManager;
    private p.duelsEngine.duel.MatchHistory matchHistory;
    private p.duelsEngine.ui.EnemyHealthBar enemyHealthBar;
    private DuelsAPI api;

    private FileConfiguration messagesConfig;

    public static DuelsEngine getInstance() { return instance; }

    @Override
    public void onEnable() {
        instance = this;
        saveDefaultConfig();
        saveResourceIfMissing("messages.yml");
        loadMessages();

        try {
            this.database = new DatabaseManager(this);
            this.database.start();
        } catch (Throwable t) {
            getLogger().severe("Fallo al iniciar la base de datos: " + t.getMessage());
            t.printStackTrace();
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        this.profileRepository = new ProfileRepository(this, database);
        this.rankManager = new RankManager(this); this.rankManager.load();
        this.kitManager = new KitManager(this); this.kitManager.load();
        this.arenaManager = new ArenaManager(this); this.arenaManager.load();
        this.duelManager = new DuelManager(this);
        this.matchmakingManager = new MatchmakingManager(this); this.matchmakingManager.start();
        this.partyManager = new PartyManager(this);
        this.practiceManager = new PracticeManager(this); this.practiceManager.start();
        this.cosmeticsManager = new CosmeticsManager(this); this.cosmeticsManager.start();
        this.matchHistory = new p.duelsEngine.duel.MatchHistory(
                getConfig().getInt("duel.match-history-size", 20));
        this.enemyHealthBar = new p.duelsEngine.ui.EnemyHealthBar(this); this.enemyHealthBar.start();
        this.api = new DuelsAPI(this);

        getServer().getPluginManager().registerEvents(new DuelListener(this), this);
        getServer().getPluginManager().registerEvents(practiceManager, this);
        getServer().getPluginManager().registerEvents(new JoinExperience(this), this);
        getServer().getPluginManager().registerEvents(new MenuListener(), this);
        getServer().getPluginManager().registerEvents(cosmeticsManager, this);
        getServer().getPluginManager().registerEvents(new p.duelsEngine.ui.ChatInput(), this);

        DuelCommand duelCmd = new DuelCommand(this);
        getCommand("duel").setExecutor(duelCmd);
        getCommand("duel").setTabCompleter(duelCmd);
        PartyCommand partyCmd = new PartyCommand(this);
        getCommand("party").setExecutor(partyCmd);
        getCommand("party").setTabCompleter(partyCmd);
        PracticeCommand practiceCmd = new PracticeCommand(this);
        getCommand("practice").setExecutor(practiceCmd);
        getCommand("practice").setTabCompleter(practiceCmd);
        AdminCommand adminCmd = new AdminCommand(this);
        getCommand("duelsadmin").setExecutor(adminCmd);
        getCommand("duelsadmin").setTabCompleter(adminCmd);

        getServer().getOnlinePlayers().forEach(p ->
                profileRepository.loadOrCreate(p.getUniqueId(), p.getName()));

        scheduleArenaReloadsAfterWorldLoad();
        printBanner();
        getLogger().info("DuelsEngine habilitado correctamente.");
    }

    private void scheduleArenaReloadsAfterWorldLoad() {
        int[] delays = {20, 100, 200};
        for (int delay : delays) {
            getServer().getScheduler().runTaskLater(this, () -> {
                if (duelManager != null && !duelManager.activeDuels().isEmpty()) return;
                int before = arenaManager.all().size();
                arenaManager.load();
                int after = arenaManager.all().size();
                if (after != before) {
                    getLogger().info("Arenas recargadas tras cargar mundos: " + before + " -> " + after);
                }
            }, delay);
        }
    }

    private void printBanner() {
        getLogger().info("");
        getLogger().info("  ____             _     ");
        getLogger().info(" |  _ \\ _   _  ___| |___ ");
        getLogger().info(" | | | | | | |/ _ \\ / __|");
        getLogger().info(" | |_| | |_| |  __/ \\__ \\");
        getLogger().info(" |____/ \\__,_|\\___|_|___/");
        getLogger().info("        Engine v" + getDescription().getVersion());
        getLogger().info(" - Kits: " + kitManager.all().size()
                + " | Arenas: " + arenaManager.all().size()
                + " | Rangos: " + rankManager.ranks().size());
        getLogger().info("");
    }

    @Override
    public void onDisable() {
        if (duelManager != null) {
            for (var d : new java.util.ArrayList<>(duelManager.activeDuels())) {
                duelManager.abort(d, "el servidor se está reiniciando.");
            }
        }
        if (matchmakingManager != null) matchmakingManager.stop();
        if (practiceManager != null) practiceManager.stop();
        if (enemyHealthBar != null) enemyHealthBar.stop();
        if (cosmeticsManager != null) cosmeticsManager.stop();
        if (profileRepository != null) {
            getServer().getOnlinePlayers().forEach(p -> profileRepository.unload(p.getUniqueId()));
            profileRepository.shutdown();
        }
        if (database != null) database.shutdown();
        getLogger().info("DuelsEngine deshabilitado.");
    }

    public void reloadAll() {
        loadMessages();
        rankManager.load();
        kitManager.load();
        arenaManager.load();
    }

    private void loadMessages() {
        File f = new File(getDataFolder(), "messages.yml");
        this.messagesConfig = YamlConfiguration.loadConfiguration(f);
    }

    private void saveResourceIfMissing(String name) {
        File f = new File(getDataFolder(), name);
        if (!f.exists()) saveResource(name, false);
    }

    public DatabaseManager getDatabase() { return database; }
    public ProfileRepository getProfileRepository() { return profileRepository; }
    public RankManager getRankManager() { return rankManager; }
    public KitManager getKitManager() { return kitManager; }
    public ArenaManager getArenaManager() { return arenaManager; }
    public DuelManager getDuelManager() { return duelManager; }
    public MatchmakingManager getMatchmakingManager() { return matchmakingManager; }
    public PartyManager getPartyManager() { return partyManager; }
    public PracticeManager getPracticeManager() { return practiceManager; }
    public CosmeticsManager getCosmeticsManager() { return cosmeticsManager; }
    public p.duelsEngine.duel.MatchHistory getMatchHistory() { return matchHistory; }
    public p.duelsEngine.ui.EnemyHealthBar getEnemyHealthBar() { return enemyHealthBar; }
    public DuelsAPI getAPI() { return api; }
    public FileConfiguration getMessagesConfig() { return messagesConfig; }
}
