/*
 * Requiem
 * Copyright (C) 2017-2023 Ladysnake
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with this program; If not, see <https://www.gnu.org/licenses>.
 */
package ladysnake.requiem.api.v1.event.minecraft;

import ladysnake.requiem.compat.fabric.loader.api.EnvType;
import ladysnake.requiem.compat.fabric.loader.api.Environment;
import ladysnake.requiem.compat.fabric.api.event.Event;
import ladysnake.requiem.compat.fabric.api.event.EventFactory;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.List;

@Environment(EnvType.CLIENT)
public interface ItemTooltipCallback {
    void onTooltipBuilt(ItemStack item, @Nullable Player player, Item.TooltipContext context, List<Component> lines);

    Event<ItemTooltipCallback> EVENT = EventFactory.createArrayBacked(ItemTooltipCallback.class,
            (listeners) -> (item, player, context, lines) -> {
                for (ItemTooltipCallback callback : listeners) {
                    callback.onTooltipBuilt(item, player, context, lines);
                }
            });
}
