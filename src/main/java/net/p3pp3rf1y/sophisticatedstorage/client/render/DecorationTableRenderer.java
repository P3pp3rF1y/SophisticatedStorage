package net.p3pp3rf1y.sophisticatedstorage.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.p3pp3rf1y.sophisticatedstorage.block.DecorationTableBlock;
import net.p3pp3rf1y.sophisticatedstorage.block.DecorationTableBlockEntity;
import net.p3pp3rf1y.sophisticatedstorage.init.ModItems;

public class DecorationTableRenderer implements BlockEntityRenderer<DecorationTableBlockEntity> {
	private static final float FLAT_ITEM_SCALE = 0.375f;
	private static final double FLAT_ITEM_HEIGHT = 1 + FLAT_ITEM_SCALE / 32 + 0.001;

	private final ItemRenderer itemRenderer;

	public DecorationTableRenderer(BlockEntityRendererProvider.Context context) {
		itemRenderer = context.getItemRenderer();
	}

	@Override
	public void render(DecorationTableBlockEntity table, float v, PoseStack poseStack, MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
		ItemStack result = table.getResult();
		if (result.isEmpty() || result.is(ModItems.PAINTBRUSH.get())) {
			return;
		}

		BakedModel model = itemRenderer.getModel(result, table.getLevel(), null, 0);
		boolean flat = !model.isGui3d() && !model.isCustomRenderer();
		poseStack.pushPose();
		poseStack.translate(0.5, flat ? FLAT_ITEM_HEIGHT : 1.125, 0.5);
		poseStack.mulPose(table.getBlockState().getValue(DecorationTableBlock.FACING).getOpposite().getRotation());
		poseStack.mulPose(Axis.XN.rotationDegrees(90));
		if (flat) {
			poseStack.translate(-0.1, 0, -0.16);
			poseStack.mulPose(Axis.YP.rotationDegrees(195));
			poseStack.mulPose(Axis.XN.rotationDegrees(90));
			poseStack.scale(FLAT_ITEM_SCALE, FLAT_ITEM_SCALE, FLAT_ITEM_SCALE);
		} else {
			poseStack.translate(0, 0, -0.1);
			poseStack.scale(0.5f, 0.5f, 0.5f);
		}
		itemRenderer.render(result, flat ? ItemDisplayContext.NONE : ItemDisplayContext.FIXED, false, poseStack, bufferSource, packedLight, packedOverlay,
				model);

		poseStack.popPose();
	}
}
