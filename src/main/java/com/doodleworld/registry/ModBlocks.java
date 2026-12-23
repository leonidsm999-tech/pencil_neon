package com.doodleworld.registry;

import com.doodleworld.DoodleWorldMod;
import com.doodleworld.block.*;
import net.minecraft.block.*;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.util.Identifier;

public class ModBlocks {
    public static final Block DOODLE_BLOCK = registerBlock("doodle_block",
            new Block(AbstractBlock.Settings.create()
                    .strength(1.5f, 3.0f)
                    .sounds(BlockSoundGroup.WOOL)
                    .luminance(s -> 4)));

    public static final Block DOODLE_ROOF = registerBlock("doodle_roof",
            new Block(AbstractBlock.Settings.create()
                    .strength(1.2f, 2.5f)
                    .sounds(BlockSoundGroup.WOOL)
                    .luminance(s -> 4)));

    public static final Block DOODLE_DOOR = registerBlock("doodle_door",
            new DoorBlock(BlockSetType.OAK, AbstractBlock.Settings.create()
                    .strength(1.2f)
                    .nonOpaque()
                    .sounds(BlockSoundGroup.WOOD)));

    public static final Block DOODLE_GLASS = registerBlock("doodle_glass",
            new TransparentBlock(AbstractBlock.Settings.create()
                    .strength(0.6f)
                    .sounds(BlockSoundGroup.GLASS)
                    .nonOpaque()
                    .allowsSpawning((state, world, pos, type) -> false)
                    .solidBlock((state, world, pos) -> false)
                    .suffocates((state, world, pos) -> false)
                    .blockVision((state, world, pos) -> false)));

    public static final Block DOODLE_FENCE = registerBlock("doodle_fence",
            new FenceBlock(AbstractBlock.Settings.create()
                    .strength(1.2f, 2.5f)
                    .sounds(BlockSoundGroup.WOOD)
                    .nonOpaque()));

    public static final Block DOODLE_CHEST = registerBlock("doodle_chest",
            new DoodleChestBlock(AbstractBlock.Settings.create()
                    .strength(1.8f, 3.0f)
                    .sounds(BlockSoundGroup.WOOD)));

    public static final Block DOODLE_FURNACE = registerBlock("doodle_furnace",
            new DoodleFurnaceBlock(AbstractBlock.Settings.create()
                    .strength(1.0f, 2.0f)
                    .sounds(BlockSoundGroup.WOOL)
                    .nonOpaque()
                    .noCollision()
                    .luminance(state -> state.get(AbstractFurnaceBlock.LIT) ? 13 : 0)));

    public static final Block DOODLE_STICKER = registerBlock("doodle_sticker",
            new DoodleStickerBlock(AbstractBlock.Settings.create()
                    .strength(0.8f, 2.0f)
                    .sounds(BlockSoundGroup.WOOL)
                    .nonOpaque()
                    .noCollision()));

    public static final Block DOODLE_THIN_WALL = registerBlock("doodle_thin_wall",
            new DoodleThinWallBlock(AbstractBlock.Settings.create()
                    .strength(0.4f, 6.0f)
                    .sounds(BlockSoundGroup.WOOL)
                    .nonOpaque()
                    .luminance(s -> 4)));

    public static final Block DOODLE_INK = registerBlock("doodle_ink",
            new DoodleInkBlock(AbstractBlock.Settings.create()
                    .strength(0.2f)
                    .sounds(BlockSoundGroup.SLIME)
                    .nonOpaque()
                    .noCollision()
                    .replaceable()));

    public static final Block DOODLE_GRID_BLOCK = registerBlock("doodle_grid_block",
            new Block(AbstractBlock.Settings.create()
                    .strength(1.0f, 2.0f)
                    .sounds(BlockSoundGroup.WOOL)
                    .luminance(s -> 5)));

    public static final BlockEntityType<DoodleChestBlockEntity> DOODLE_CHEST_BE = Registry.register(
            Registries.BLOCK_ENTITY_TYPE,
            Identifier.of(DoodleWorldMod.MOD_ID, "doodle_chest"),
            BlockEntityType.Builder.create(DoodleChestBlockEntity::new, DOODLE_CHEST).build()
    );

    public static final BlockEntityType<DoodleFurnaceBlockEntity> DOODLE_FURNACE_BE = Registry.register(
            Registries.BLOCK_ENTITY_TYPE,
            Identifier.of(DoodleWorldMod.MOD_ID, "doodle_furnace"),
            BlockEntityType.Builder.create(DoodleFurnaceBlockEntity::new, DOODLE_FURNACE).build()
    );

    public static final BlockEntityType<DoodleStickerBlockEntity> DOODLE_STICKER_BE = Registry.register(
            Registries.BLOCK_ENTITY_TYPE,
            Identifier.of(DoodleWorldMod.MOD_ID, "doodle_sticker"),
            BlockEntityType.Builder.create(DoodleStickerBlockEntity::new, DOODLE_STICKER).build()
    );

    private static Block registerBlock(String name, Block block) {
        Identifier id = Identifier.of(DoodleWorldMod.MOD_ID, name);
        Registry.register(Registries.ITEM, id, new BlockItem(block, new Item.Settings()));
        return Registry.register(Registries.BLOCK, id, block);
    }

    public static boolean isDoodleBlock(Block block) {
        return block == DOODLE_BLOCK || block == DOODLE_ROOF || block == DOODLE_DOOR
                || block == DOODLE_GLASS || block == DOODLE_FENCE
                || block == DOODLE_CHEST || block == DOODLE_FURNACE || block == DOODLE_STICKER
                || block == DOODLE_THIN_WALL || block == DOODLE_INK || block == DOODLE_GRID_BLOCK;
    }

    public static void register() {
    }
}
