/*
 * This file is part of Baritone.
 * Licensed under the GNU Lesser General Public License, version 3 or later.
 */
package baritone.api.process;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import java.util.Set;

/** Hunts selected loaded mob types and collects nearby item drops. */
public interface IMobFarmProcess extends IBaritoneProcess {
    void farm(Set<EntityType<?>> entityTypes);
    void cancel();
    boolean isTarget(Entity entity);
}
