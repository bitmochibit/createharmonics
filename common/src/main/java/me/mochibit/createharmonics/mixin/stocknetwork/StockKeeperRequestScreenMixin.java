package me.mochibit.createharmonics.mixin.stocknetwork;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.simibubi.create.content.logistics.stockTicker.StockKeeperRequestScreen;
import me.mochibit.createharmonics.content.records.EtherealRecordItem;
import me.mochibit.createharmonics.content.records.RecordUtilities;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Locale;

@Mixin(StockKeeperRequestScreen.class)
public abstract class StockKeeperRequestScreenMixin {

    @ModifyExpressionValue(
            method = "refreshSearchResults",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/lang/String;toLowerCase(Ljava/util/Locale;)Ljava/lang/String;",
                    ordinal = 1
            )
    )
    private String createharmonics$appendAudioName(String original, @Local(name = "stack") ItemStack stack) {
        if (!(stack.getItem() instanceof EtherealRecordItem)) return original;

        String audioName = RecordUtilities.INSTANCE.getAudioName(stack);
        if (audioName == null || audioName.isBlank()) return original;

        return original + " " + audioName.toLowerCase(Locale.ROOT);
    }
}