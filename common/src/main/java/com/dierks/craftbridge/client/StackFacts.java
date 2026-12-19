package com.dierks.craftbridge.client;

import com.dierks.craftbridge.link.ItemIdentity;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/**
 * What {@link ItemIdentity} asks about a stack, read from the game's own components.
 *
 * <p>The server reads the same components the same way before it writes its rules (its copy is
 * {@code link.nms.PaperItemBlobs}), which is what lets this side follow them: a rule that says
 * "told apart by {@code homecraftmanagement:food}" means the same tag on both.
 */
public final class StackFacts implements ItemIdentity.Facts {

    /** Where a Bukkit server keeps a stack's persistent data inside {@code minecraft:custom_data}. */
    private static final String PDC = "PublicBukkitValues";

    private final ItemStack stack;
    /** The stack's custom data, copied out once and only if a rule asks for a key in it. */
    private CompoundTag pdc;
    private boolean pdcRead;

    public StackFacts(ItemStack stack) {
        this.stack = stack;
    }

    @Override
    public String item() {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    @Override
    public String pdc(String key) {
        if (!pdcRead) {
            pdcRead = true;
            CustomData data = stack.get(DataComponents.CUSTOM_DATA);
            if (data != null && data.copyTag().get(PDC) instanceof CompoundTag values) {
                pdc = values;
            }
        }
        Tag value = pdc == null ? null : pdc.get(key);
        return value == null ? null : value.toString();
    }

    @Override
    public String customName() {
        Component name = stack.get(DataComponents.CUSTOM_NAME);
        return name == null ? null : name.getString();
    }

    @Override
    public Object data() {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data == null || data.isEmpty() ? null : data;
    }

    @Override
    public Object patch() {
        DataComponentPatch patch = stack.getComponentsPatch();
        return patch.isEmpty() ? null : patch;
    }

    @Override
    public Object patchWithoutLook() {
        DataComponentPatch patch = stack.getComponentsPatch().forget(type -> type == DataComponents.ITEM_MODEL);
        return patch.isEmpty() ? null : patch;
    }
}
