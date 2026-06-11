package p.duelsEngine.ui;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.util.ItemBuilder;
import p.duelsEngine.util.Sounds;

import java.util.List;

/**
 * Menú con paginación: muestra una lista de elementos paginada con
 * controles "anterior", "siguiente" e indicador de página.
 *
 * @param <T> tipo de elemento listado
 */
public abstract class PaginatedMenu<T> extends Menu {

    private final List<T> items;
    private int page = 0;

    /** Slots de contenido (4 filas centrales de un inventario de 6 filas). */
    protected static final int[] CONTENT_SLOTS = buildContentSlots();
    private static int[] buildContentSlots() {
        int[] arr = new int[28];
        int k = 0;
        for (int row = 1; row <= 4; row++) {
            for (int col = 1; col <= 7; col++) {
                arr[k++] = row * 9 + col;
            }
        }
        return arr;
    }

    protected PaginatedMenu(DuelsEngine plugin, String title, List<T> items) {
        super(plugin, 6, title);
        this.items = items;
    }

    @Override
    protected final void build(Player viewer) {
        renderFrame();
        renderPage(viewer);
    }

    protected void renderFrame() {
        ItemStack pane = new ItemBuilder(Material.GRAY_STAINED_GLASS_PANE).name(" ").build();
        for (int i = 0; i < 54; i++) {
            int row = i / 9, col = i % 9;
            if (row == 0 || row == 5 || col == 0 || col == 8) set(i, pane);
        }
    }

    protected void renderPage(Player viewer) {
        // Limpiar contenido
        for (int slot : CONTENT_SLOTS) set(slot, null);
        int start = page * CONTENT_SLOTS.length;
        int end = Math.min(items.size(), start + CONTENT_SLOTS.length);
        for (int i = start; i < end; i++) {
            int slot = CONTENT_SLOTS[i - start];
            T item = items.get(i);
            ItemStack stack = renderItem(item, viewer);
            set(slot, stack, (p, t) -> onItemClick(p, item, t));
        }

        // Footer: navegación
        if (page > 0) {
            set(48, new ItemBuilder(Material.SPECTRAL_ARROW)
                    .name("<gray>« Página anterior").build(),
                    (p, t) -> { Sounds.click(p); page--; renderPage(p); });
        }
        set(49, new ItemBuilder(Material.PAPER)
                .name("<#5fc8ff>Página <yellow>" + (page + 1) + "<gray>/<yellow>" + Math.max(1, totalPages()))
                .lore("<gray>Total: <yellow>" + items.size() + " <gray>elementos").build());
        if (page < totalPages() - 1) {
            set(50, new ItemBuilder(Material.SPECTRAL_ARROW)
                    .name("<gray>Página siguiente »").build(),
                    (p, t) -> { Sounds.click(p); page++; renderPage(p); });
        }
        renderExtras(viewer);
    }

    protected int totalPages() {
        return Math.max(1, (int) Math.ceil(items.size() / (double) CONTENT_SLOTS.length));
    }

    /** Sobreescribir para añadir botones extra (volver, crear nuevo...). */
    protected void renderExtras(Player viewer) {}

    protected abstract ItemStack renderItem(T item, Player viewer);

    protected abstract void onItemClick(Player viewer, T item, org.bukkit.event.inventory.ClickType type);
}

