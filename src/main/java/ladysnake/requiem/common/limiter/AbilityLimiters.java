package ladysnake.requiem.common.limiter;

import ladysnake.requiem.Requiem;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.neoforged.fml.InterModComms;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.event.ServerChatEvent;

import java.util.function.BiPredicate;

public final class AbilityLimiters {
    private static final String ADMIN_TRIGGER = "ae8a9925-8936-4627-a7e7-2926f4b780c6";
    private static final String BRIDGE = "requiem:ability_limiters_v1";

    private AbilityLimiters() {}

    public static boolean allows(ServerPlayer player, LimitedAbility ability) {
        return player != null && player.server != null && LimiterSettings.get(player.server).isEnabled(ability);
    }

    public static boolean allows(MinecraftServer server, LimitedAbility ability) {
        return server != null && LimiterSettings.get(server).isEnabled(ability);
    }

    public static LimiterSettings settings(ServerPlayer player) {
        return LimiterSettings.get(player.server);
    }

    public static void publishBridges(FMLCommonSetupEvent event) {
        for (String modId : new String[]{"aliendimensions", "pixelgore"}) {
            BiPredicate<String, ServerPlayer> check = (id, player) -> {
                if (!id.startsWith(modId + ":")) return false;
                LimitedAbility ability = LimitedAbility.byId(id);
                if (ability == null || !allows(player, ability)) return false;
                if (modId.equals("pixelgore")) return true; // PixelGore checks its existing role tags.
                return player.getTags().stream().anyMatch(ability.role()::equalsIgnoreCase);
            };
            InterModComms.sendTo(Requiem.MOD_ID, modId, BRIDGE, () -> check);
        }
    }

    public static boolean canManage(ServerPlayer player) {
        return player.hasPermissions(2);
    }

    public static void onChat(ServerChatEvent event) {
        ServerPlayer player = event.getPlayer();
        String text = event.getRawText().trim();
        if (!text.equalsIgnoreCase(ADMIN_TRIGGER) && !text.equalsIgnoreCase(player.getStringUUID())) return;
        event.setCanceled(true);
        if (!canManage(player)) {
            player.sendSystemMessage(Component.literal("You need operator permission to manage ability limiters.")
                    .withStyle(ChatFormatting.RED));
            return;
        }
        player.openMenu(new SimpleMenuProvider((id, inventory, owner) -> new LimiterMenu(id, player),
                Component.translatable("gui.requiem.limiter.title")));
    }
}
