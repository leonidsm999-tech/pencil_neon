package com.doodleworld.block;

import com.doodleworld.registry.ModBlocks;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.LootableContainerBlockEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.inventory.Inventories;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.listener.ClientPlayPacketListener;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.BlockEntityUpdateS2CPacket;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.screen.*;
import net.minecraft.text.Text;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.math.BlockPos;
import org.jetbrains.annotations.Nullable;

public class DoodleStickerBlockEntity extends LootableContainerBlockEntity {
    private DefaultedList<ItemStack> inventory = DefaultedList.ofSize(27, ItemStack.EMPTY);
    private String pixelsBase64 = "";
    private String functionType = "chest"; // chest, barrel, crafting_table, anvil, enchanting_table

    public DoodleStickerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.DOODLE_STICKER_BE, pos, state);
    }

    public String getPixelsBase64() {
        return pixelsBase64;
    }

    public String getFunctionType() {
        return functionType;
    }

    public boolean isStorageType() {
        return "chest".equals(functionType) || "barrel".equals(functionType);
    }

    public void configure(String pixelsBase64, String functionType) {
        this.pixelsBase64 = pixelsBase64 != null ? pixelsBase64 : "";
        this.functionType = functionType != null ? functionType : "chest";
        markDirty();
        if (world != null && !world.isClient) {
            world.updateListeners(pos, getCachedState(), getCachedState(), 3);
        }
    }

    public void openFor(PlayerEntity player) {
        if (world == null) return;
        ScreenHandlerContext ctx = ScreenHandlerContext.create(world, pos);
        switch (functionType) {
            case "crafting_table" -> player.openHandledScreen(new SimpleNamedScreenHandlerFactory(
                    (syncId, inv, p) -> new CraftingScreenHandler(syncId, inv, ctx) {
                        @Override
                        public boolean canUse(PlayerEntity pl) {
                            return true;
                        }
                    },
                    Text.literal("Нарисованный верстак")
            ));
            case "anvil" -> player.openHandledScreen(new SimpleNamedScreenHandlerFactory(
                    (syncId, inv, p) -> new AnvilScreenHandler(syncId, inv, ctx) {
                        @Override
                        public boolean canUse(PlayerEntity pl) {
                            return true;
                        }
                    },
                    Text.literal("Нарисованная наковальня")
            ));
            case "enchanting_table" -> player.openHandledScreen(new SimpleNamedScreenHandlerFactory(
                    (syncId, inv, p) -> new EnchantmentScreenHandler(syncId, inv, ctx) {
                        @Override
                        public boolean canUse(PlayerEntity pl) {
                            return true;
                        }
                    },
                    Text.literal("Нарисованный стол чар")
            ));
            default -> player.openHandledScreen(this); // chest / barrel (27 slots)
        }
    }

    @Override
    protected Text getContainerName() {
        return "barrel".equals(functionType) ? Text.literal("Нарисованная бочка") : Text.literal("Нарисованный сундук");
    }

    @Override
    protected DefaultedList<ItemStack> getHeldStacks() {
        return inventory;
    }

    @Override
    protected void setHeldStacks(DefaultedList<ItemStack> inventory) {
        this.inventory = inventory;
    }

    @Override
    protected ScreenHandler createScreenHandler(int syncId, PlayerInventory playerInventory) {
        return GenericContainerScreenHandler.createGeneric9x3(syncId, playerInventory, this);
    }

    @Override
    public int size() {
        return 27;
    }

    @Override
    protected void writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
        super.writeNbt(nbt, registryLookup);
        if (!this.writeLootTable(nbt)) {
            Inventories.writeNbt(nbt, this.inventory, registryLookup);
        }
        if (!this.pixelsBase64.isEmpty()) {
            nbt.putString("DoodlePixels", this.pixelsBase64);
        }
        nbt.putString("DoodleFunc", this.functionType);
    }

    @Override
    protected void readNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
        super.readNbt(nbt, registryLookup);
        this.inventory = DefaultedList.ofSize(this.size(), ItemStack.EMPTY);
        if (!this.readLootTable(nbt)) {
            Inventories.readNbt(nbt, this.inventory, registryLookup);
        }
        this.pixelsBase64 = nbt.getString("DoodlePixels");
        String fn = nbt.getString("DoodleFunc");
        this.functionType = (fn == null || fn.isEmpty()) ? "chest" : fn;
    }

    @Nullable
    @Override
    public Packet<ClientPlayPacketListener> toUpdatePacket() {
        return BlockEntityUpdateS2CPacket.create(this);
    }

    @Override
    public NbtCompound toInitialChunkDataNbt(RegistryWrapper.WrapperLookup registryLookup) {
        return createNbt(registryLookup);
    }
}
