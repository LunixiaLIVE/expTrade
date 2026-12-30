package net.lunix.exptrade.fabric;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.lunix.exptrade.ExpTradeCommon;
import net.minecraft.resources.Identifier;

/**
 * The threshold attachment old versions saved in player NBT. Registered only so it can
 * be removed from player save files; its value is never read.
 */
public class PlayerAttachments {

    public static final AttachmentType<Integer> THRESHOLD = AttachmentRegistry.create(
            Identifier.fromNamespaceAndPath(ExpTradeCommon.MOD_ID, "threshold"),
            builder -> builder.persistent(Codec.INT).initializer(() -> 0)
    );
}
