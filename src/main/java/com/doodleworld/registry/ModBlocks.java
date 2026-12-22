package com.doodleworld.registry;

import com.doodleworld.DoodleWorldMod;
import net.minecraft.block.*;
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

    private static Block registerBlock(String name, Block block) {
        Identifier id = Identifier.of(DoodleWorldMod.MOD_ID, name);
        Registry.register(Registries.ITEM, id, new BlockItem(block, new Item.Settings()));
        return Registry.register(Registries.BLOCK, id, block);
    }

    public static boolean isDoodleBlock(Block block) {
        return block == DOODLE_BLOCK || block == DOODLE_ROOF || block == DOODLE_DOOR || block == DOODLE_GLASS;
    }

    public static void register() {
    }
}
