package ladysnake.requiem.common.locki;

import java.util.Locale;

/**
 * Mirrors PixelGore's 10 chemical {@code ReducingAgent} flames of Haures so Phenex's
 * craftable bouncing flaming stones and fire abilities use the exact 10 Haures fire types,
 * seamlessly delegating to PixelGore when installed and providing full standalone behavior otherwise.
 */
public enum HauresFlameType {
    CARMINE("carmine", "Lithium", 0xE6194B, "carmim", "litio", "lithium"),
    RED("red", "Strontium", 0xFF1E1E, "vermelho", "estroncio", "strontium", "sangue"),
    ORANGE("orange", "Calcium", 0xFF7F00, "laranja", "calcio", "calcium"),
    YELLOW("yellow", "Sodium", 0xFFE600, "amarelo", "sodio", "sodium"),
    YELLOW_GREEN("yellow_green", "Borax", 0xA6E22E, "verde_amarelo", "amarelo_verde", "borax", "lima"),
    GREEN("green", "Copper Sulfate", 0x00E640, "verde", "cobre", "verdete"),
    BLUE("blue", "Copper Chloride", 0x00BFFF, "azul", "plasma", "ciano"),
    VIOLET("violet", "Potassium Chloride", 0x8A2BE2, "violeta", "potassio", "astral"),
    PURPLE("purple", "Magnesium Sulfate", 0xDA70D6, "roxo", "purpura", "magnesio"),
    BLACK("black", "Wither", 0x141414, "preto", "negro", "vazio", "wither");

    private final String id;
    private final String chemicalName;
    private final int rgb;
    private final String[] aliases;

    HauresFlameType(String id, String chemicalName, int rgb, String... aliases) {
        this.id = id;
        this.chemicalName = chemicalName;
        this.rgb = rgb;
        this.aliases = aliases;
    }

    public String getSerializedName() {
        return id;
    }

    public String id() {
        return id;
    }

    public String translationKey() {
        return "requiem.haures_flame." + id;
    }

    public String chemicalName() {
        return chemicalName;
    }

    public int rgb() {
        return rgb;
    }

    public float redF() {
        return ((rgb >> 16) & 0xFF) / 255.0F;
    }

    public float greenF() {
        return ((rgb >> 8) & 0xFF) / 255.0F;
    }

    public float blueF() {
        return (rgb & 0xFF) / 255.0F;
    }

    public HauresFlameType next() {
        HauresFlameType[] all = values();
        return all[(ordinal() + 1) % all.length];
    }

    public static HauresFlameType byOrdinal(int ord) {
        HauresFlameType[] all = values();
        if (ord < 0 || ord >= all.length) return CARMINE;
        return all[ord];
    }

    public static HauresFlameType byInput(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String clean = raw.trim().toLowerCase(Locale.ROOT)
            .replace('-', '_')
            .replace(' ', '_')
            .replace("á", "a")
            .replace("ã", "a")
            .replace("â", "a")
            .replace("é", "e")
            .replace("ê", "e")
            .replace("í", "i")
            .replace("ó", "o")
            .replace("ô", "o")
            .replace("ú", "u");
        for (HauresFlameType type : values()) {
            if (type.id.equals(clean) || type.name().toLowerCase(Locale.ROOT).equals(clean)) {
                return type;
            }
            for (String alias : type.aliases) {
                if (alias.equals(clean)) {
                    return type;
                }
            }
        }
        try {
            int idx = Integer.parseInt(clean);
            if (idx >= 0 && idx < values().length) {
                return values()[idx];
            }
        } catch (NumberFormatException ignored) {}
        return null;
    }
}
