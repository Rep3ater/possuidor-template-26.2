package ladysnake.requiem.common.limiter;

import net.neoforged.fml.ModList;

import java.util.List;

public enum LimitedAbility {
    // --- Haures ---
    HAURES_WORLD("requiem:haures_world", "Haures", "Requiem", "Customizar dimensão (World!)", false),
    HAURES_FIRE("pixelgore:haures_fire", "Haures", "PixelGore", "Fogo demoníaco e colírios", false),
    HAURES_CAT_DISGUISE("requiem:haures_cat_disguise", "Haures", "Requiem", "Duque: Poção de Skin de Gato (5 tipos)", true),
    HAURES_PRINCE_DICE("requiem:haures_prince_dice", "Haures", "Requiem", "Príncipe: Dado de Buffs e Debuffs", true),
    HAURES_FIRE_PORTALS("requiem:haures_fire_portals", "Haures", "Requiem + PixelGore", "Fogo de Haures acende portal de Obsidiana", true),
    HAURES_FIRE_DECAY("requiem:haures_fire_decay", "Haures", "Requiem + PixelGore", "Fogo de Haures apaga fora da Netherrack", true),
    ALIEN_RIFT_CREATE("aliendimensions:rift_create", "Haures", "Alien Dimensions", "Criar e sintonizar fendas", false),
    ALIEN_RIFT_ENTER("aliendimensions:rift_enter", "Haures", "Alien Dimensions", "Entrar em fendas e salto", false),

    // --- Phenex ---
    PHENEX_POWERS("requiem:phenex_powers", "Phenex", "Requiem", "Poderes clássicos, pergaminho e radar", false),
    PHENEX_LAB("pixelgore:phenex_lab", "Phenex", "PixelGore", "Laboratório molecular (/phenex)", false),
    PHENEX_REBIRTH("requiem:phenex_rebirth", "Phenex", "Requiem", "Chat na morte e Renascer distante", true),
    PHENEX_DEATH_INVENTORY("requiem:phenex_death_inventory", "Phenex", "Requiem", "Inventário pós-morte aleatório por categoria", true),
    PHENEX_FLAMING_STONES("requiem:phenex_flaming_stones", "Phenex", "Requiem + PixelGore", "Forjar Vaso no Fogo de Haures & Pedras", true),
    PHENEX_SOUL_MIXING("requiem:phenex_soul_mixing", "Phenex", "Requiem", "Misturar 2 almas nas mãos com fuga", true),
    PHENEX_SOUL_ATTACKS("requiem:phenex_soul_attacks", "Phenex", "Requiem", "Cometa, Vórtice, Golpe de Alma e Cérebro", true),

    // --- Marbas ---
    MARBAS_HOMUNCULI("requiem:marbas_homunculi", "Marbas", "Requiem", "Homúnculos e ritual do caldeirão", false),
    MARBAS_SURGERY("pixelgore:marbas_surgery", "Marbas", "PixelGore", "Cirurgia e separação de alma", false),
    MARBAS_CANNABIS("requiem:marbas_cannabis", "Marbas", "Requiem", "Cultivo de Cannabis, infusões e Buzz", true),

    // --- Amon & God ---
    AMON_PAST("requiem:amon_past", "Amon & God", "Requiem", "Amon Passado: rebobinar linha do tempo", true),
    AMON_PRESENT("requiem:amon_present", "Amon & God", "Requiem", "Amon Presente: congelar construção", true),
    AMON_FUTURE("requiem:amon_future", "Amon & God", "Requiem", "Amon Futuro: simulação e reset letal", true),
    GOD_POWERS("requiem:god_powers", "Amon & God", "Requiem", "Poderes de God: domínio, avanço e cena", true),

    // --- Espíritos ---
    LOCKI_SPIRIT("requiem:locki_spirit", "Espíritos", "Requiem", "Locki: visão astral, raízes e maçãs", true),
    PARMENIDES_GHOST("requiem:parmenides_ghost", "Espíritos", "Requiem", "Parmenides: projeções e troca Nether", true),
    SOUL_REACTORS("requiem:soul_reactors", "Espíritos", "Requiem", "Reator de Almas, Chicote e prisão", true);

    public static final List<LimitedAbility> ALL = List.of(values());
    public static final List<String> ROLES = ALL.stream().map(LimitedAbility::role).distinct().toList();

    private final String id;
    private final String role;
    private final String modName;
    private final String label;
    private final boolean defaultEnabled;

    LimitedAbility(String id, String role, String modName, String label, boolean defaultEnabled) {
        this.id = id;
        this.role = role;
        this.modName = modName;
        this.label = label;
        this.defaultEnabled = defaultEnabled;
    }

    public String id() { return id; }
    public String role() { return role; }
    public String modName() { return modName; }
    public String label() { return label; }
    public boolean defaultEnabled() { return defaultEnabled; }

    public boolean isAvailable() {
        String namespace = id.substring(0, id.indexOf(':'));
        ModList list = ModList.get();
        return list == null || list.isLoaded(namespace);
    }

    static LimitedAbility byId(String id) {
        return ALL.stream().filter(ability -> ability.id.equals(id)).findFirst().orElse(null);
    }
}
