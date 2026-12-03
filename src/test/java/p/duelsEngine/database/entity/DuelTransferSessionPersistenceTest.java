package p.duelsEngine.database.entity;

import org.hibernate.SessionFactory;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.cfg.AvailableSettings;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class DuelTransferSessionPersistenceTest {

    @Test
    void sqliteSchemaCanPersistAndUpdateTransferSession() {
        Map<String, Object> settings = new HashMap<>();
        settings.put(AvailableSettings.JAKARTA_JDBC_DRIVER, "org.sqlite.JDBC");
        settings.put(AvailableSettings.JAKARTA_JDBC_URL, "jdbc:sqlite::memory:");
        settings.put(AvailableSettings.DIALECT, "org.hibernate.community.dialect.SQLiteDialect");
        settings.put(AvailableSettings.HBM2DDL_AUTO, "create-drop");
        settings.put(AvailableSettings.SHOW_SQL, false);

        StandardServiceRegistry registry = new StandardServiceRegistryBuilder()
                .applySettings(settings)
                .build();
        try (SessionFactory factory = new MetadataSources(registry)
                .addAnnotatedClass(DuelTransferSession.class)
                .addAnnotatedClass(DuelTransferNode.class)
                .buildMetadata()
                .buildSessionFactory()) {
            Instant now = Instant.parse("2026-07-21T12:00:00Z");
            factory.inTransaction(session -> session.persist(new DuelTransferSession(
                    "8ff3ad61-9455-4b51-a3e6-09de4b71c51c", "ONE_V_ONE", "CURRENT", null,
                    "a", "b", "a,b", "payload", now, now.plusSeconds(30))));
            factory.inTransaction(session -> session.persist(new DuelTransferNode(
                    "duels-1", "1.0.0", 2, 2, true, "ENABLED", "iron", now)));

            factory.inTransaction(session -> {
                DuelTransferSession entity = session.find(DuelTransferSession.class,
                        "8ff3ad61-9455-4b51-a3e6-09de4b71c51c");
                assertNotNull(entity);
                entity.setArrived("a,b");
                entity.setState("ACTIVE");
            });

            factory.inTransaction(session -> {
                DuelTransferNode node = session.find(DuelTransferNode.class, "duels-1");
                assertNotNull(node);
                assertEquals(2, node.getArenaCount());
                node.markOffline(now.plusSeconds(5));
            });

            factory.inTransaction(session -> {
                DuelTransferSession entity = session.find(DuelTransferSession.class,
                        "8ff3ad61-9455-4b51-a3e6-09de4b71c51c");
                assertEquals("ACTIVE", entity.getState());
                assertEquals("a,b", entity.getArrived());
                assertNull(entity.getPracticeDifficulty());
                entity.setState("COMPLETED");
            });

            factory.inTransaction(session -> session.createMutationQuery("""
                            delete from DuelTransferSession
                            where state in ('COMPLETED', 'CANCELLED') and updatedAt < :cutoff
                            """)
                    .setParameter("cutoff", Instant.now().plusSeconds(1))
                    .executeUpdate());
            factory.inTransaction(session -> assertNull(session.find(DuelTransferSession.class,
                    "8ff3ad61-9455-4b51-a3e6-09de4b71c51c")));
        } finally {
            StandardServiceRegistryBuilder.destroy(registry);
        }
    }
}
