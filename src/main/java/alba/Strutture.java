package alba;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.type.Stairs;

/** Strutture generate dal plugin Ultima Alba. Tutte le funzioni sono sincrone. */
final class Strutture {
    private Strutture() {}

    static void santuario(Block altare, boolean rovine) {
        Material pietra = rovine ? Material.POLISHED_BLACKSTONE_BRICKS : Material.PURPUR_BLOCK;
        Material dettaglio = rovine ? Material.CRYING_OBSIDIAN : Material.AMETHYST_BLOCK;
        int y = altare.getY();
        // Piattaforma 13x13 con bordo e quattro pilastri.
        for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) {
            Block b = altare.getWorld().getBlockAt(altare.getX() + x, y - 1, altare.getZ() + z);
            b.setType(Math.abs(x) == 6 || Math.abs(z) == 6 ? dettaglio : pietra, false);
        }
        for (int x : new int[]{-5, 5}) for (int z : new int[]{-5, 5}) {
            colonna(altare.getRelative(x, 0, z), rovine ? Material.POLISHED_BLACKSTONE : Material.PURPUR_PILLAR, 5);
            altare.getRelative(x, 5, z).setType(Material.SOUL_LANTERN, false);
        }
        // Gradini d'accesso sui quattro lati.
        for (int i = -2; i <= 2; i++) {
            altare.getRelative(i, -1, -7).setType(pietra, false);
            altare.getRelative(i, -1, 7).setType(pietra, false);
            altare.getRelative(-7, -1, i).setType(pietra, false);
            altare.getRelative(7, -1, i).setType(pietra, false);
        }
        altare.getRelative(0, 0, 0).setType(rovine ? Material.ENCHANTING_TABLE : Material.RESPAWN_ANCHOR, false);
        altare.getRelative(0, 1, 0).setType(Material.AIR, false);
        altare.getRelative(0, 2, 0).setType(Material.AIR, false);
    }

    static void torre(Block base) {
        Material muro = Material.DEEPSLATE_BRICKS;
        int h = 9;
        for (int y = 0; y < h; y++) {
            for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
                boolean bordo = Math.abs(x) == 2 || Math.abs(z) == 2;
                if (bordo && !(y < 3 && x == 0 && z == -2))
                    base.getRelative(x, y, z).setType(muro, false);
                else if (y > 0) base.getRelative(x, y, z).setType(Material.AIR, false);
            }
        }
        for (int y : new int[]{3, 6, 8}) {
            for (int x = -2; x <= 2; x++) {
                base.getRelative(x, y, -2).setType(Material.CRACKED_DEEPSLATE_BRICKS, false);
                base.getRelative(x, y, 2).setType(Material.CRACKED_DEEPSLATE_BRICKS, false);
            }
            for (int z = -1; z <= 1; z++) {
                base.getRelative(-2, y, z).setType(Material.CRACKED_DEEPSLATE_BRICKS, false);
                base.getRelative(2, y, z).setType(Material.CRACKED_DEEPSLATE_BRICKS, false);
            }
        }
        base.getRelative(0, h, 0).setType(Material.SOUL_LANTERN, false);
        base.getRelative(0, 1, -2).setType(Material.AIR, false);
        base.getRelative(0, 2, -2).setType(Material.AIR, false);
    }

    static void laboratorio(Block base) {
        stanza(base, 9, 7, 9, Material.POLISHED_DEEPSLATE, Material.TINTED_GLASS);
        for (int x = -3; x <= 3; x += 3) for (int z = -3; z <= 3; z += 3) {
            colonna(base.getRelative(x, 0, z), Material.IRON_BLOCK, 4);
            base.getRelative(x, 4, z).setType(Material.SOUL_LANTERN, false);
        }
        base.getRelative(0, 1, 0).setType(Material.BREWING_STAND, false);
        base.getRelative(2, 1, 0).setType(Material.SMITHING_TABLE, false);
        base.getRelative(-2, 1, 0).setType(Material.CRAFTER, false);
        base.getRelative(0, 1, 2).setType(Material.BARREL, false);
        base.getRelative(0, 1, -4).setType(Material.IRON_DOOR, false);
    }

    static void relitto(Block base) {
        // Navetta precipitata, inclinata visivamente con ali spezzate.
        stanza(base, 11, 4, 7, Material.CUT_COPPER, Material.GRAY_STAINED_GLASS);
        for (int x = -8; x <= 8; x++) {
            int z = (int) Math.round(Math.abs(x) * 0.35);
            base.getRelative(x, 0, z).setType(Material.LIGHTNING_ROD, false);
            base.getRelative(x, 1, z).setType(x % 2 == 0 ? Material.COPPER_BLOCK : Material.EXPOSED_COPPER, false);
        }
        base.getRelative(0, 1, 0).setType(Material.LODESTONE, false);
        base.getRelative(0, 2, 0).setType(Material.AMETHYST_CLUSTER, false);
        base.getRelative(-2, 1, 1).setType(Material.FIRE, false);
        base.getRelative(3, 1, -1).setType(Material.FIRE, false);
        base.getRelative(0, 1, 3).setType(Material.BARREL, false);
    }

    private static void stanza(Block base, int larghezza, int altezza, int profondita,
                               Material muro, Material vetro) {
        int hx = larghezza / 2, hz = profondita / 2;
        for (int y = 0; y <= altezza; y++) {
            for (int x = -hx; x <= hx; x++) for (int z = -hz; z <= hz; z++) {
                boolean bordo = x == -hx || x == hx || z == -hz || z == hz;
                if (y == 0 || y == altezza) base.getRelative(x, y, z).setType(muro, false);
                else if (bordo) {
                    boolean finestra = (Math.abs(x) == hx && y >= 2 && y <= altezza - 1 && z % 2 == 0)
                            || (Math.abs(z) == hz && y >= 2 && y <= altezza - 1 && x % 2 == 0);
                    base.getRelative(x, y, z).setType(finestra ? vetro : muro, false);
                } else base.getRelative(x, y, z).setType(Material.AIR, false);
            }
        }
        // Apertura sul lato -Z.
        for (int y = 1; y <= 2; y++) base.getRelative(0, y, -hz).setType(Material.AIR, false);
    }

    private static void colonna(Block base, Material materiale, int altezza) {
        for (int y = 0; y < altezza; y++) base.getRelative(0, y, 0).setType(materiale, false);
    }
}
