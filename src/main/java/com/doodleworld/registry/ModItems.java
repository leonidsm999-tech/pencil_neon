package com.doodleworld.registry;

import com.doodleworld.DoodleWorldMod;
import com.doodleworld.item.DragonScrollItem;
import com.doodleworld.item.EraserItem;
import com.doodleworld.item.MagicPencilItem;
import com.doodleworld.item.PaperAirplaneItem;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroup;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

public class ModItems {
    public static final Item BASIC_PENCIL = register("basic_pencil", new MagicPencilItem(new Item.Settings().maxCount(1), 1));
    public static final Item GRAPHITE_PENCIL = register("graphite_pencil", new MagicPencilItem(new Item.Settings().maxCount(1), 2));
    public static final Item RAINBOW_PENCIL = register("rainbow_pencil", new MagicPencilItem(new Item.Settings().maxCount(1), 3));
    public static final Item ERASER = register("eraser", new EraserItem(new Item.Settings().maxCount(1)));
    public static final Item LIVING_LEAD = register("living_lead", new Item(new Item.Settings()));
    public static final Item DRAGON_SCROLL = register("dragon_sketch_scroll", new DragonScrollItem(new Item.Settings().maxCount(1)));
    public static final Item PAPER_AIRPLANE = register("paper_airplane", new PaperAirplaneItem(new Item.Settings().maxCount(16)));

    public static final ItemGroup DOODLE_GROUP = Registry.register(
            Registries.ITEM_GROUP,
            Identifier.of(DoodleWorldMod.MOD_ID, "doodle_group"),
            FabricItemGroup.builder()
                    .icon(() -> new ItemStack(BASIC_PENCIL))
                    .displayName(Text.translatable("itemGroup.doodleworld"))
                    .entries((ctx, entries) -> {
                        ItemStack p1 = new ItemStack(BASIC_PENCIL);
                        p1.set(ModComponents.PENCIL_INK, 100);
                        entries.add(p1);
                        ItemStack p2 = new ItemStack(GRAPHITE_PENCIL);
                        p2.set(ModComponents.PENCIL_INK, 250);
                        entries.add(p2);
                        ItemStack p3 = new ItemStack(RAINBOW_PENCIL);
                        p3.set(ModComponents.PENCIL_INK, 500);
                        entries.add(p3);
                        entries.add(ERASER);
                        entries.add(LIVING_LEAD);
                        entries.add(DRAGON_SCROLL);
                        entries.add(PAPER_AIRPLANE);
                        entries.add(ModBlocks.DOODLE_BLOCK);
                        entries.add(ModBlocks.DOODLE_ROOF);
                        entries.add(ModBlocks.DOODLE_DOOR);
                        entries.add(ModBlocks.DOODLE_GLASS);
                        entries.add(ModBlocks.DOODLE_FENCE);
                        entries.add(ModBlocks.DOODLE_CHEST);
                        entries.add(ModBlocks.DOODLE_FURNACE);
                    })
                    .build()
    );

    private static Item register(String name, Item item) {
        return Registry.register(Registries.ITEM, Identifier.of(DoodleWorldMod.MOD_ID, name), item);
    }

    public static void register() {
    }
}
