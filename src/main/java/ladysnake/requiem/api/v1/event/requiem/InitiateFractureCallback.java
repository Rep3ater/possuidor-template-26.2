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
package ladysnake.requiem.api.v1.event.requiem;

import ladysnake.requiem.compat.fabric.api.event.Event;
import ladysnake.requiem.compat.fabric.api.event.EventFactory;
import net.minecraft.server.level.ServerPlayer;

@FunctionalInterface
public interface InitiateFractureCallback {
    boolean performFracture(ServerPlayer player);

    Event<InitiateFractureCallback> EVENT = EventFactory.createArrayBacked(InitiateFractureCallback.class,
        callbacks -> player -> {
            for (InitiateFractureCallback callback : callbacks) {
                if (callback.performFracture(player)) {
                    return true;
                }
            }
            return false;
        });
}

