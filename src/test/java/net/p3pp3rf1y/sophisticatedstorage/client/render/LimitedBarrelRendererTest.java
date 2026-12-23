package net.p3pp3rf1y.sophisticatedstorage.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Matrix4f;
import com.mojang.math.Vector3f;
import com.mojang.math.Vector4f;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.inventory.InventoryMenu;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.*;

class LimitedBarrelRendererTest {
	@BeforeAll
	static void setup() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@AfterEach
	void clearCache() {
		LimitedBarrelRenderer.clearCountCache();
	}

	@Test
	void countLabelsReuseLayoutAndInvalidateForFontChangesAndReloads() {
		Font font = mock(Font.class);
		StringSplitter splitter = mock(StringSplitter.class);
		when(font.getSplitter()).thenReturn(splitter);
		when(splitter.stringWidth(any(FormattedCharSequence.class))).thenReturn(12.5f);

		LimitedBarrelRenderer.CountLabel label = LimitedBarrelRenderer.getCountLabel(font, 100000, 6);
		assertEquals(12.5f, label.width());
		assertSame(label, LimitedBarrelRenderer.getCountLabel(font, 100000, 6));
		verify(splitter).stringWidth(any(FormattedCharSequence.class));
		assertNotSame(label, LimitedBarrelRenderer.getCountLabel(font, 100000, 5));

		Font changedFont = mock(Font.class);
		when(changedFont.getSplitter()).thenReturn(splitter);
		assertNotSame(label, LimitedBarrelRenderer.getCountLabel(changedFont, 100000, 6));

		LimitedBarrelRenderer.CountLabel beforeReload = LimitedBarrelRenderer.getCountLabel(font, 100000, 6);
		LimitedBarrelRenderer.clearCountCache();
		assertNotSame(beforeReload, LimitedBarrelRenderer.getCountLabel(font, 100000, 6));
	}

	@ParameterizedTest
	@ValueSource(floats = {0.25f, 0.5f, 1f})
	void fillVerticesPreserveTransformAndSpriteWrapper(float fillLevel) {
		PoseStack poseStack = new PoseStack();
		poseStack.translate(0.5, 0.5, 0.5);
		poseStack.mulPose(Vector3f.YP.rotationDegrees(90));
		poseStack.scale(3 / 80f, fillLevel * 68 / 80f, 1);
		VertexConsumer consumer = mock(VertexConsumer.class, CALLS_REAL_METHODS);
		VertexConsumer underlying = mock(VertexConsumer.class);
		when(consumer.vertex(anyDouble(), anyDouble(), anyDouble())).thenReturn(underlying);
		when(consumer.color(anyInt(), anyInt(), anyInt(), anyInt())).thenReturn(underlying);
		when(consumer.uv(anyFloat(), anyFloat())).thenReturn(underlying);
		when(consumer.normal(anyFloat(), anyFloat(), anyFloat())).thenReturn(underlying);
		Vector3f normal = new Vector3f(0, 1, 0);
		normal.transform(poseStack.last().normal());

		LimitedBarrelRenderer.renderFillVertex(consumer, poseStack.last(), new Vector4f(), normal, 0, 1, 3 / 128f, 0, 0.5f, 7, 9);

		verify(consumer).uv(3 / 128f, 0);
		verify(consumer).normal(normal.x(), normal.y(), normal.z());
		verify(consumer).overlayCoords(7);
		verify(consumer).uv2(9);
		verify(consumer).endVertex();
		verifyNoInteractions(underlying);
	}

	@Test
	void bakedGlyphMeshReplaysVerticesWithPoseColorAndLight() {
		RenderType type = RenderType.solid();
		Font font = fontDrawing(buffers -> buffers.getBuffer(type).vertex(1, 2, 3).color(255, 255, 255, 255).uv(0.25F, 0.5F).uv2(0, 0).endVertex());
		LimitedBarrelRenderer.CountLabel label = LimitedBarrelRenderer.getCountLabel(font, 64, 5);
		assertNotNull(label.mesh());

		MultiBufferSource buffers = mock(MultiBufferSource.class);
		VertexConsumer output = mock(VertexConsumer.class);
		when(buffers.getBuffer(type)).thenReturn(output);
		label.mesh().render(Matrix4f.createTranslateMatrix(1, 1, 1), buffers, 0x00112233, 0xF000F0);

		verify(output).vertex(2.0, 3.0, 4.0);
		verify(output).color(0x11, 0x22, 0x33, 0xFF);
		verify(output).uv(0.25F, 0.5F);
		verify(output).uv2(0xF000F0);
		verify(output).endVertex();
	}

	@Test
	void countLabelsFallBackToFontRenderingForUnsupportedOrEmptyGlyphOutput() {
		Font unsupported = fontDrawing(buffers -> buffers.getBuffer(RenderType.solid()).color(200, 255, 255, 255));
		assertNull(LimitedBarrelRenderer.getCountLabel(unsupported, 64, 5).mesh());

		Font empty = fontDrawing(buffers -> {
		});
		assertNull(LimitedBarrelRenderer.getCountLabel(empty, 64, 5).mesh());
	}

	@Test
	void countLabelCacheEvictsLeastRecentlyUsedEntryAndPromotesHits() {
		Font font = mock(Font.class, withSettings().stubOnly());
		StringSplitter splitter = mock(StringSplitter.class, withSettings().stubOnly());
		when(font.getSplitter()).thenReturn(splitter);

		LimitedBarrelRenderer.CountLabel first = LimitedBarrelRenderer.getCountLabel(font, 1, 5);
		LimitedBarrelRenderer.CountLabel second = LimitedBarrelRenderer.getCountLabel(font, 2, 5);
		for (int count = 3; count <= 4096; count++) {
			LimitedBarrelRenderer.getCountLabel(font, count, 5);
		}
		assertSame(first, LimitedBarrelRenderer.getCountLabel(font, 1, 5));
		LimitedBarrelRenderer.getCountLabel(font, 4097, 5);

		assertSame(first, LimitedBarrelRenderer.getCountLabel(font, 1, 5));
		assertNotSame(second, LimitedBarrelRenderer.getCountLabel(font, 2, 5));
	}

	@ParameterizedTest
	@CsvSource({"-1, 0", "0.5, 0.5", "2.5, 1"})
	void fillBarClampsFillLevelAndKeepsUnitNormal(float fillLevel, float expectedFill) {
		PoseStack poseStack = new PoseStack();
		poseStack.mulPose(Vector3f.XP.rotationDegrees(90));
		VertexConsumer consumer = mock(VertexConsumer.class);

		LimitedBarrelRenderer.renderFillLevel(poseStack, consumer, new Vector4f(), new Vector3f(), 15, 0, fillLevel, 0, 0, true, false);

		ArgumentCaptor<Double> z = ArgumentCaptor.forClass(Double.class);
		verify(consumer, times(4)).vertex(anyDouble(), anyDouble(), z.capture());
		assertEquals(expectedFill * 68 / 80F, z.getAllValues().get(0) - z.getAllValues().get(1), 1e-6);

		ArgumentCaptor<Float> v = ArgumentCaptor.forClass(Float.class);
		verify(consumer, times(4)).uv(anyFloat(), v.capture());
		assertEquals((1 - expectedFill) * 68 / 128F, v.getAllValues().get(0), 1e-6);

		ArgumentCaptor<Float> normalX = ArgumentCaptor.forClass(Float.class);
		ArgumentCaptor<Float> normalY = ArgumentCaptor.forClass(Float.class);
		ArgumentCaptor<Float> normalZ = ArgumentCaptor.forClass(Float.class);
		verify(consumer, times(4)).normal(normalX.capture(), normalY.capture(), normalZ.capture());
		assertEquals(0, normalX.getValue(), 1e-6);
		assertEquals(0, normalY.getValue(), 1e-6);
		assertEquals(1, normalZ.getValue(), 1e-6);
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void fillBarsResolveOneVertexBufferPerBarrel(boolean translucent) {
		try (MockedStatic<Minecraft> client = mockStatic(Minecraft.class)) {
			TextureAtlas atlas = mock(TextureAtlas.class);
			when(atlas.location()).thenReturn(InventoryMenu.BLOCK_ATLAS);
			TextureAtlasSprite sprite = mock(TextureAtlasSprite.class);
			when(sprite.atlas()).thenReturn(atlas);
			VertexConsumer consumer = mock(VertexConsumer.class);
			when(sprite.wrap(any())).thenReturn(consumer);
			Minecraft minecraft = mock(Minecraft.class);
			client.when(Minecraft::getInstance).thenReturn(minecraft);
			when(minecraft.getTextureAtlas(InventoryMenu.BLOCK_ATLAS)).thenReturn(location -> sprite);
			MultiBufferSource buffers = mock(MultiBufferSource.class);

			LimitedBarrelRenderer.renderFillBars(List.of(0.25F, 0.5F, 0.75F, 1F), new PoseStack(), buffers, 15, 0, translucent);

			verify(buffers).getBuffer(any(RenderType.class));
			verify(consumer, times(16)).endVertex();

			clearInvocations(buffers);
			LimitedBarrelRenderer.renderFillBars(List.of(), new PoseStack(), buffers, 15, 0, translucent);
			LimitedBarrelRenderer.renderFillBars(List.of(1F, 1F, 1F, 1F, 1F), new PoseStack(), buffers, 15, 0, translucent);
			verifyNoInteractions(buffers);
		}
	}

	private static Font fontDrawing(GlyphOutput glyphOutput) {
		Font font = mock(Font.class);
		when(font.getSplitter()).thenReturn(mock(StringSplitter.class));
		when(font.drawInBatch(any(FormattedCharSequence.class), anyFloat(), anyFloat(), anyInt(), anyBoolean(), any(Matrix4f.class),
				any(MultiBufferSource.class), anyBoolean(), anyInt(), anyInt())).thenAnswer(invocation -> {
					glyphOutput.draw(invocation.getArgument(6));
					return 0;
				});
		return font;
	}

	private interface GlyphOutput {
		void draw(MultiBufferSource buffers);
	}
}
