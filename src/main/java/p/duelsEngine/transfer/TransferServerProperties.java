package p.duelsEngine.transfer;

import org.bukkit.Server;

/** Consulta del valor Transfer que Leaf/Paper cargó realmente al iniciar. */
final class TransferServerProperties {

    enum Acceptance { ENABLED, DISABLED, UNKNOWN, NOT_REQUIRED }

    private TransferServerProperties() {}

    static Acceptance readAcceptance(Server server) {
        if (server == null) return Acceptance.UNKNOWN;
        return server.isAcceptingTransfers() ? Acceptance.ENABLED : Acceptance.DISABLED;
    }
}
