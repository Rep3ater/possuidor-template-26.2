package ladysnake.requiem.common.limiter;

import ladysnake.requiem.Requiem;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.EnumMap;
import java.util.function.Supplier;

public final class LimiterMenu extends AbstractContainerMenu {
    public static final DeferredRegister<MenuType<?>> TYPES = DeferredRegister.create(Registries.MENU, Requiem.MOD_ID);
    public static final Supplier<MenuType<LimiterMenu>> TYPE = TYPES.register("ability_limiters",
            () -> new MenuType<>(LimiterMenu::new, FeatureFlags.DEFAULT_FLAGS));

    public enum State { LOADING, LOCKED, ENABLED, UNAVAILABLE }

    private static final int PARAM_BUTTON_BASE = 60;
    private static final int ROLE_BULK_BUTTON_BASE = 80;
    public static final int BUTTON_ENABLE_ALL = 100;
    public static final int BUTTON_LOCK_ALL = 101;
    public static final int BUTTON_RESET_DEFAULTS = 102;

    private final EnumMap<LimitedAbility, DataSlot> states = new EnumMap<>(LimitedAbility.class);
    private final EnumMap<LimiterSettings.IntParam, DataSlot> paramSlots = new EnumMap<>(LimiterSettings.IntParam.class);
    private final LimiterSettings settings;

    private LimiterMenu(int id, Inventory inventory) {
        this(id, (LimiterSettings) null);
    }

    LimiterMenu(int id, ServerPlayer player) {
        this(id, LimiterSettings.get(player.server));
    }

    private LimiterMenu(int id, LimiterSettings settings) {
        super(TYPE.get(), id);
        this.settings = settings;
        for (LimitedAbility ability : LimitedAbility.ALL) {
            DataSlot slot = DataSlot.standalone();
            this.states.put(ability, slot);
            addDataSlot(slot);
        }
        for (LimiterSettings.IntParam param : LimiterSettings.IntParam.VALUES) {
            DataSlot slot = DataSlot.standalone();
            slot.set(param.defaultValue());
            this.paramSlots.put(param, slot);
            addDataSlot(slot);
        }
        refreshStates();
    }

    private void refreshStates() {
        if (settings == null) return;
        states.forEach((ability, slot) -> {
            State state = State.UNAVAILABLE;
            if (ability.isAvailable()) {
                state = settings.isEnabled(ability) ? State.ENABLED : State.LOCKED;
            }
            slot.set(state.ordinal());
        });
        paramSlots.forEach((param, slot) -> slot.set(settings.getParam(param)));
    }

    public State state(LimitedAbility ability) {
        int ord = states.get(ability).get();
        State[] values = State.values();
        return (ord >= 0 && ord < values.length) ? values[ord] : State.LOADING;
    }

    public int paramValue(LimiterSettings.IntParam param) {
        DataSlot slot = paramSlots.get(param);
        return slot != null ? param.clamp(slot.get()) : param.defaultValue();
    }

    public static int buttonId(LimitedAbility ability, boolean enable) {
        return ability.ordinal() * 2 + (enable ? 1 : 0);
    }

    public static int paramButtonId(LimiterSettings.IntParam param, boolean increment) {
        return PARAM_BUTTON_BASE + param.ordinal() * 2 + (increment ? 1 : 0);
    }

    public static int roleBulkButtonId(int roleIndex, boolean enable) {
        return ROLE_BULK_BUTTON_BASE + roleIndex * 2 + (enable ? 1 : 0);
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (!(player instanceof ServerPlayer operator) || !AbilityLimiters.canManage(operator)
                || operator.containerMenu != this || settings == null || id < 0) {
            return false;
        }
        int abilityButtonLimit = LimitedAbility.ALL.size() * 2;
        if (id < abilityButtonLimit) {
            LimitedAbility ability = LimitedAbility.ALL.get(id / 2);
            if (!ability.isAvailable()) return false;
            settings.setEnabled(ability, id % 2 == 1);
            broadcastChanges();
            return true;
        }
        int paramLimit = PARAM_BUTTON_BASE + LimiterSettings.IntParam.VALUES.length * 2;
        if (id >= PARAM_BUTTON_BASE && id < paramLimit) {
            int offset = id - PARAM_BUTTON_BASE;
            LimiterSettings.IntParam param = LimiterSettings.IntParam.VALUES[offset / 2];
            settings.stepParam(param, offset % 2 == 1);
            broadcastChanges();
            return true;
        }
        int roleLimit = ROLE_BULK_BUTTON_BASE + LimitedAbility.ROLES.size() * 2;
        if (id >= ROLE_BULK_BUTTON_BASE && id < roleLimit) {
            int offset = id - ROLE_BULK_BUTTON_BASE;
            String role = LimitedAbility.ROLES.get(offset / 2);
            settings.setRoleAll(role, offset % 2 == 1);
            broadcastChanges();
            return true;
        }
        if (id == BUTTON_ENABLE_ALL) {
            settings.setAllAvailable(true);
            broadcastChanges();
            return true;
        }
        if (id == BUTTON_LOCK_ALL) {
            settings.setAllAvailable(false);
            broadcastChanges();
            return true;
        }
        if (id == BUTTON_RESET_DEFAULTS) {
            settings.resetDefaults();
            broadcastChanges();
            return true;
        }
        return false;
    }

    @Override
    public void broadcastChanges() {
        refreshStates();
        super.broadcastChanges();
    }

    @Override
    public boolean stillValid(Player player) {
        return !(player instanceof ServerPlayer operator) || AbilityLimiters.canManage(operator);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int slot) {
        return ItemStack.EMPTY;
    }
}
