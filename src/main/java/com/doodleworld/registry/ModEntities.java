package com.doodleworld.registry;

import com.doodleworld.DoodleWorldMod;
import com.doodleworld.entity.DoodleDragonEntity;
import com.doodleworld.entity.DoodleFriendEntity;
import com.doodleworld.entity.DoodleMobEntity;
import com.doodleworld.entity.DoodlePlaneEntity;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;

public class ModEntities {
    public static final EntityType<DoodleMobEntity> DOODLE_MOB = Registry.register(
            Registries.ENTITY_TYPE,
            Identifier.of(DoodleWorldMod.MOD_ID, "doodle_mob"),
            EntityType.Builder.create(DoodleMobEntity::new, SpawnGroup.MONSTER)
                    .dimensions(0.75f, 1.9f)
                    .build()
    );

    public static final EntityType<DoodleDragonEntity> DOODLE_DRAGON = Registry.register(
            Registries.ENTITY_TYPE,
            Identifier.of(DoodleWorldMod.MOD_ID, "doodle_dragon"),
            EntityType.Builder.create(DoodleDragonEntity::new, SpawnGroup.MONSTER)
                    .dimensions(3.2f, 2.4f)
                    .build()
    );

    public static final EntityType<DoodleFriendEntity> DOODLE_FRIEND = Registry.register(
            Registries.ENTITY_TYPE,
            Identifier.of(DoodleWorldMod.MOD_ID, "doodle_friend"),
            EntityType.Builder.create(DoodleFriendEntity::new, SpawnGroup.CREATURE)
                    .dimensions(0.75f, 1.85f)
                    .build()
    );

    public static final EntityType<DoodlePlaneEntity> DOODLE_PLANE = Registry.register(
            Registries.ENTITY_TYPE,
            Identifier.of(DoodleWorldMod.MOD_ID, "doodle_plane"),
            EntityType.Builder.create(DoodlePlaneEntity::new, SpawnGroup.MONSTER)
                    .dimensions(2.2f, 1.1f)
                    .build()
    );

    public static void register() {
        FabricDefaultAttributeRegistry.register(DOODLE_MOB, DoodleMobEntity.createDoodleAttributes());
        FabricDefaultAttributeRegistry.register(DOODLE_DRAGON, DoodleDragonEntity.createDragonAttributes());
        FabricDefaultAttributeRegistry.register(DOODLE_FRIEND, DoodleFriendEntity.createFriendAttributes());
        FabricDefaultAttributeRegistry.register(DOODLE_PLANE, DoodlePlaneEntity.createPlaneAttributes());
    }
}
