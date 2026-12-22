package com.dierks.craftbridge.client.worn;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;

import java.util.List;

/**
 * One thing this client draws as part of a living model's own part, because the server can only
 * place a display entity beside it: what is worn for it to be drawn, which of the pack's item
 * models it is, and where it sits.
 *
 * <p>Nothing here is the unicorn's: another piece (on a player, say) is another constant, given
 * to a {@link WornPieceLayer} on that entity's renderer.
 *
 * @param name           what the log calls it
 * @param equipmentAsset drawn when the worn item's {@code equippable} names this equipment asset
 * @param itemModel      the item model drawn, as the server's resource pack defines it
 * @param part           the model part it is fixed to, by its names from the model's root down
 * @param adult          where it sits on that part of the adult model
 * @param baby           where it sits on that part of the baby model, which is another shape
 */
public record WornPiece(String name, Identifier equipmentAsset, Identifier itemModel, List<String> part,
                        Fit adult, Fit baby) {

    public WornPiece {
        part = List.copyOf(part);
    }

    /** Whether {@code worn} is the armour (or clothing) this piece belongs to. */
    public boolean goesWith(ItemStack worn) {
        if (worn == null || worn.isEmpty()) {
            return false;
        }
        Equippable equippable = worn.get(DataComponents.EQUIPPABLE);
        return equippable != null && equippable.assetId()
                .map(asset -> asset.identifier().equals(equipmentAsset))
                .orElse(false);
    }

    /** Whether {@code shown}, the item of a server's display, is this very piece. */
    public boolean isShownBy(ItemStack shown) {
        return shown != null && !shown.isEmpty() && itemModel.equals(shown.get(DataComponents.ITEM_MODEL));
    }

    /**
     * Move {@code pose} from the model's space to where the piece is drawn: down the model from its
     * root to {@link #part}, through every part's own current transform, then to the fit.
     *
     * @return false when a part on the way is hidden, and the piece with it
     * @throws java.util.NoSuchElementException when the model has no such part
     */
    public boolean place(ModelPart root, boolean isBaby, PoseStack pose) {
        // The root counts: a grown horse is a tenth larger than its model's numbers, and that
        // scale sits on the root part.
        ModelPart at = root;
        if (!at.visible) {
            return false;
        }
        at.translateAndRotate(pose);
        for (String name : part) {
            at = at.getChild(name);
            if (!at.visible) {
                return false;
            }
            at.translateAndRotate(pose);
        }
        (isBaby ? baby : adult).place(pose);
        return true;
    }

    /**
     * Where a piece sits on its part, in the part's own space: sixteenths of a block, y down, the
     * front towards negative z. The item model's middle (8, 8, 8), the point an item display
     * stands on, comes to rest here, with the item model's own up pointing up the part.
     *
     * @param scale the item model's size, one being a block, before any scale of the model itself
     */
    public record Fit(float x, float y, float z, float scale) {

        void place(PoseStack pose) {
            pose.translate(x / 16.0F, y / 16.0F, z / 16.0F);
            // A living model is drawn upside down (x and y negated); this turns the item upright.
            pose.scale(-scale, -scale, scale);
        }
    }
}
