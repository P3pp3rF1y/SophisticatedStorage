package net.p3pp3rf1y.sophisticatedstorage.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Matrix4f;
import com.mojang.math.Vector3f;
import com.mojang.math.Vector4f;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.Material;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextComponent;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.p3pp3rf1y.sophisticatedcore.util.CountAbbreviator;
import net.p3pp3rf1y.sophisticatedstorage.SophisticatedStorage;
import net.p3pp3rf1y.sophisticatedstorage.block.BarrelBlock;
import net.p3pp3rf1y.sophisticatedstorage.block.LimitedBarrelBlock;
import net.p3pp3rf1y.sophisticatedstorage.block.LimitedBarrelBlockEntity;
import net.p3pp3rf1y.sophisticatedstorage.block.StorageBlockBase;
import net.p3pp3rf1y.sophisticatedstorage.block.VerticalFacing;

import javax.annotation.Nullable;
import java.util.List;

import static net.minecraft.client.Minecraft.UNIFORM_FONT;

public class LimitedBarrelRenderer extends BarrelRenderer<LimitedBarrelBlockEntity> {

	public static final Material FILL_INDICATORS_TEXTURE = new Material(InventoryMenu.BLOCK_ATLAS, SophisticatedStorage.getRL("entity/fill_indicators"));
	private static final float MULTIPLE_ITEMS_FONT_SCALE = 1 / 96f;
	private static final float SINGLE_ITEM_FONT_SCALE = 1 / 48f;
	private static final float BAR_OFFSET = 1 / 16f / 5f;
	private static final float BAR_WIDTH = 3 / 16f / 5f;
	private static final Style COUNT_DISPLAY_STYLE = Style.EMPTY.withFont(UNIFORM_FONT).withBold(true);
	private static final int MAX_LABELS = 4096;
	// Render-thread only.
	private static final Long2ObjectLinkedOpenHashMap<CountLabel> COUNT_LABELS = new Long2ObjectLinkedOpenHashMap<>();
	private static final ThreadLocal<Vector4f> SCRATCH_POSITION = ThreadLocal.withInitial(Vector4f::new);
	private static final ThreadLocal<Vector3f> SCRATCH_NORMAL = ThreadLocal.withInitial(Vector3f::new);
	private static Font cachedFont;
	private final DisplayItemRenderer displayItemRenderer = new DisplayItemRenderer(0.5, new Vec3(0, 0, -1 / 16D));
	private final DisplayItemRenderer flatDisplayItemRenderer = new DisplayItemRenderer(0.5, Vec3.ZERO);

	@Override
	public void render(LimitedBarrelBlockEntity blockEntity, float partialTick, PoseStack poseStack, MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
		BlockState blockState = blockEntity.getBlockState();
		if (blockEntity.isPacked() || !(blockState.getBlock() instanceof StorageBlockBase)
				|| (!blockEntity.hasDynamicRenderer() && !blockEntity.shouldShowCounts() && !holdsItemThatShowsUpgrades() && !blockEntity.shouldShowUpgrades())) {
			return;
		}
		boolean flatTop = blockState.getValue(BarrelBlock.FLAT_TOP);

		Direction horizontalFacing = blockState.getValue(LimitedBarrelBlock.HORIZONTAL_FACING);
		renderItemCounts(blockEntity, poseStack, bufferSource, packedLight, flatTop, horizontalFacing, blockState.getValue(LimitedBarrelBlock.VERTICAL_FACING));

		renderFrontFace(blockEntity, poseStack, bufferSource, packedLight, packedOverlay, blockState, flatTop, horizontalFacing);
		renderHiddenTier(blockEntity, poseStack, bufferSource, packedLight, packedOverlay);
		renderHiddenLock(blockEntity, poseStack, bufferSource, packedLight, packedOverlay);
	}

	private void renderFrontFace(LimitedBarrelBlockEntity blockEntity, PoseStack poseStack, MultiBufferSource bufferSource, int packedLight, int packedOverlay, BlockState blockState, boolean flatTop, Direction horizontalFacing) {
		if (blockEntity.hasDynamicRenderer() || holdsItemThatShowsUpgrades() || blockEntity.shouldShowUpgrades() || blockEntity.shouldShowFillLevels() || holdsItemThatShowsFillLevels()) {
			poseStack.pushPose();

			poseStack.translate(0.5, 0.5, 0.5);
			poseStack.mulPose(DisplayItemRenderer.getNorthBasedRotation(horizontalFacing));
			VerticalFacing verticalFacing = blockState.getValue(LimitedBarrelBlock.VERTICAL_FACING);
			if (verticalFacing != VerticalFacing.NO) {
				poseStack.mulPose(DisplayItemRenderer.getNorthBasedRotation(verticalFacing.getDirection()));
			}
			poseStack.translate(-0.5, -0.5, -(0.5 - (flatTop ? 0 : 1 / 16f)));

			if (blockEntity.hasDynamicRenderer()) {
				renderDisplayItems(blockEntity, poseStack, bufferSource, packedLight, packedOverlay, flatTop);
			}

			boolean holdsItemThatShowsUpgrades = holdsItemThatShowsUpgrades();
			if (blockEntity.shouldShowUpgrades() || holdsItemThatShowsUpgrades) {
				renderUpgrades(blockEntity, poseStack, bufferSource, packedLight, packedOverlay, flatTop, holdsItemThatShowsUpgrades);
			}

			if (blockEntity.shouldShowFillLevels() || holdsItemThatShowsFillLevels()) {
				renderFillLevels(blockEntity, poseStack, bufferSource, packedLight, packedOverlay);
			}


			poseStack.popPose();
		}
	}

	private void renderUpgrades(LimitedBarrelBlockEntity blockEntity, PoseStack poseStack, MultiBufferSource bufferSource, int packedLight, int packedOverlay, boolean flatTop, boolean holdsItemThatShowsUpgrades) {
		if (flatTop) {
			flatDisplayItemRenderer.renderUpgradeItems(blockEntity, poseStack, bufferSource, packedLight, packedOverlay, holdsItemThatShowsUpgrades, shouldShowDisabledUpgradesDisplay(blockEntity));
		} else {
			displayItemRenderer.renderUpgradeItems(blockEntity, poseStack, bufferSource, packedLight, packedOverlay, holdsItemThatShowsUpgrades, shouldShowDisabledUpgradesDisplay(blockEntity));
		}
	}

	private void renderFillLevels(LimitedBarrelBlockEntity blockEntity, PoseStack poseStack, MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
		boolean translucentRender = !blockEntity.shouldShowFillLevels() && holdsToolInToggleFillLevelDisplay();
		renderFillBars(blockEntity.getSlotFillLevels(), poseStack, bufferSource, packedLight, packedOverlay, translucentRender);
	}

	static void renderFillBars(List<Float> slotFillLevels, PoseStack poseStack, MultiBufferSource bufferSource, int packedLight, int packedOverlay, boolean translucentRender) {
		int slots = slotFillLevels.size();
		if (slots < 1 || slots > 4) {
			return;
		}

		VertexConsumer consumer;
		if (translucentRender) {
			//noinspection resource
			TextureAtlasSprite sprite = FILL_INDICATORS_TEXTURE.sprite();
			consumer = sprite.wrap(bufferSource.getBuffer(RenderType.entityTranslucent(sprite.atlas().location())));
		} else {
			consumer = FILL_INDICATORS_TEXTURE.buffer(bufferSource, RenderType::entityCutoutNoCull);
		}
		Vector4f position = SCRATCH_POSITION.get();
		Vector3f normal = SCRATCH_NORMAL.get();

		poseStack.pushPose();
		poseStack.translate(0, 0, -0.001);

		switch (slots) {
			case 1 -> renderFillLevel(poseStack, consumer, position, normal, packedLight, packedOverlay, slotFillLevels.get(0), 1 / 16F, 1 / 16F, true, translucentRender);
			case 2 -> {
				renderFillLevel(poseStack, consumer, position, normal, packedLight, packedOverlay, slotFillLevels.get(0), 1 / 16F, 9 / 16F, false, translucentRender);
				renderFillLevel(poseStack, consumer, position, normal, packedLight, packedOverlay, slotFillLevels.get(1), 1 / 16F, 1 / 16F, false, translucentRender);
			}
			case 3 -> {
				renderFillLevel(poseStack, consumer, position, normal, packedLight, packedOverlay, slotFillLevels.get(0), 1 / 16F, 9 / 16F, false, translucentRender);
				renderFillLevel(poseStack, consumer, position, normal, packedLight, packedOverlay, slotFillLevels.get(1), 14 / 16F, 1 / 16F, false, translucentRender);
				renderFillLevel(poseStack, consumer, position, normal, packedLight, packedOverlay, slotFillLevels.get(2), 1 / 16F, 1 / 16F, false, translucentRender);
			}
			case 4 -> {
				renderFillLevel(poseStack, consumer, position, normal, packedLight, packedOverlay, slotFillLevels.get(0), 14 / 16F, 9 / 16F, false, translucentRender);
				renderFillLevel(poseStack, consumer, position, normal, packedLight, packedOverlay, slotFillLevels.get(1), 1 / 16F, 9 / 16F, false, translucentRender);
				renderFillLevel(poseStack, consumer, position, normal, packedLight, packedOverlay, slotFillLevels.get(2), 14 / 16F, 1 / 16F, false, translucentRender);
				renderFillLevel(poseStack, consumer, position, normal, packedLight, packedOverlay, slotFillLevels.get(3), 1 / 16F, 1 / 16F, false, translucentRender);
			}
		}
		poseStack.popPose();
	}

	private void renderDisplayItems(LimitedBarrelBlockEntity blockEntity, PoseStack poseStack, MultiBufferSource bufferSource, int packedLight, int packedOverlay, boolean flatTop) {
		if (flatTop) {
			flatDisplayItemRenderer.renderDisplayItems(blockEntity, poseStack, bufferSource, packedLight, packedOverlay, !blockEntity.hasFullyDynamicRenderer());
		} else {
			displayItemRenderer.renderDisplayItems(blockEntity, poseStack, bufferSource, packedLight, packedOverlay, !blockEntity.hasFullyDynamicRenderer());
		}
	}

	private void renderItemCounts(LimitedBarrelBlockEntity blockEntity, PoseStack poseStack, MultiBufferSource bufferSource, int packedLight, boolean flatTop, Direction horizontalFacing, VerticalFacing verticalFacing) {
		if (!blockEntity.shouldShowCounts()) {
			return;
		}

		poseStack.pushPose();

		poseStack.translate(0.5, 0.5, 0.5);
		poseStack.mulPose(DisplayItemRenderer.getNorthBasedRotation(horizontalFacing.getOpposite()));// because of the font flipping
		if (verticalFacing != VerticalFacing.NO) {
			poseStack.mulPose(DisplayItemRenderer.getNorthBasedRotation(verticalFacing.getDirection().getOpposite()));// because of the font flipping
		}
		poseStack.translate(0.5, -0.5, 0.5);

		List<Integer> slotCounts = blockEntity.getSlotCounts();
		float countDisplayYOffset = -(slotCounts.size() == 1 ? 0.25f : 0.11f);
		for (int displayItemIndex = 0; displayItemIndex < slotCounts.size(); displayItemIndex++) {
			int count = slotCounts.get(displayItemIndex);
			if (count <= 0) {
				continue;
			}

			poseStack.pushPose();
			Vector3f frontOffset = DisplayItemRenderer.getDisplayItemIndexFrontOffset(displayItemIndex, slotCounts.size());

			double xTranslation = -frontOffset.x();
			float yTranslation = frontOffset.y() + countDisplayYOffset;
			double zTranslation = 0.001 - (flatTop ? 0 : 0.75 / 16D);
			poseStack.translate(xTranslation, yTranslation, zTranslation);

			float scale = slotCounts.size() == 1 ? SINGLE_ITEM_FONT_SCALE : MULTIPLE_ITEMS_FONT_SCALE;
			poseStack.scale(scale, -scale, scale);
			Font font = Minecraft.getInstance().font;
			CountLabel label = getCountLabel(font, count, slotCounts.size() == 1 ? 6 : 5);
			poseStack.translate(-label.width() / 2f, 0, 0);
			int color = blockEntity.getSlotColor(displayItemIndex);
			Matrix4f pose = poseStack.last().pose();
			if (label.mesh() != null) {
				label.mesh().render(pose, bufferSource, color, packedLight);
			} else {
				font.drawInBatch(label.text(), 0, 0, color, false, pose, bufferSource, false, 0, packedLight);
			}

			poseStack.popPose();
		}
		poseStack.popPose();
	}

	public static void clearCountCache() {
		COUNT_LABELS.clear();
		cachedFont = null;
	}

	static CountLabel getCountLabel(Font font, int count, int maxCharacters) {
		if (cachedFont != font) {
			clearCountCache();
			cachedFont = font;
		}
		long key = ((long) maxCharacters << 32) | (count & 0xFFFFFFFFL);
		CountLabel label = COUNT_LABELS.getAndMoveToFirst(key);
		if (label == null) {
			FormattedCharSequence text = new TextComponent(CountAbbreviator.abbreviate(count, maxCharacters)).withStyle(COUNT_DISPLAY_STYLE).getVisualOrderText();
			label = new CountLabel(text, font.getSplitter().stringWidth(text), bakeGlyphMesh(font, text));
			if (COUNT_LABELS.size() >= MAX_LABELS) {
				COUNT_LABELS.removeLast();
			}
			COUNT_LABELS.putAndMoveToFirst(key, label);
		}
		return label;
	}

	@Nullable
	private static CountGlyphMesh bakeGlyphMesh(Font font, FormattedCharSequence text) {
		CountGlyphMesh mesh = new CountGlyphMesh();
		try {
			Matrix4f identity = new Matrix4f();
			identity.setIdentity();
			font.drawInBatch(text, 0, 0, 0xFFFFFFFF, false, identity, mesh, false, 0, 0);
			mesh.freeze();
			return mesh.isEmpty() ? null : mesh;
		} catch (UnsupportedOperationException e) {
			return null;
		}
	}

	record CountLabel(FormattedCharSequence text, float width, @Nullable CountGlyphMesh mesh) {}

	static void renderFillLevel(PoseStack poseStack, VertexConsumer consumer, Vector4f position, Vector3f normal, int packedLight, int packedOverlay, float fillLevel, float x, float y, boolean large, boolean translucentRender) {
		float clampedFill = Math.max(0, Math.min(1, fillLevel));
		int barHeight = large ? 14 : 6;
		float height = clampedFill * BAR_OFFSET * (barHeight * 5 - 2);
		float minU = large ? 0 : 3 / 128F;
		float maxV = large ? 68 / 128F : 28 / 128F;
		float maxU = minU + 3 / 128F;
		float minV = (1 - clampedFill) * maxV;
		float alpha = translucentRender ? 0.5F : 1;

		poseStack.pushPose();
		poseStack.translate(x + BAR_OFFSET, y + BAR_OFFSET, 0);
		PoseStack.Pose pose = poseStack.last();
		normal.set(0, 1, 0);
		normal.transform(pose.normal());
		renderFillVertex(consumer, pose, position, normal, 0, height, maxU, minV, alpha, packedOverlay, packedLight);
		renderFillVertex(consumer, pose, position, normal, 0, 0, maxU, maxV, alpha, packedOverlay, packedLight);
		renderFillVertex(consumer, pose, position, normal, BAR_WIDTH, 0, minU, maxV, alpha, packedOverlay, packedLight);
		renderFillVertex(consumer, pose, position, normal, BAR_WIDTH, height, minU, minV, alpha, packedOverlay, packedLight);
		poseStack.popPose();
	}

	static void renderFillVertex(VertexConsumer consumer, PoseStack.Pose pose, Vector4f position, Vector3f normal, float x, float y, float u, float v, float alpha, int packedOverlay, int packedLight) {
		position.set(x, y, 0, 1);
		position.transform(pose.pose());
		consumer.vertex(position.x(), position.y(), position.z());
		consumer.color(1, 1, 1, alpha);
		consumer.uv(u, v);
		consumer.overlayCoords(packedOverlay);
		consumer.uv2(packedLight);
		consumer.normal(normal.x(), normal.y(), normal.z());
		consumer.endVertex();
	}
}
