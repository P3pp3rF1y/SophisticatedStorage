package net.p3pp3rf1y.sophisticatedstorage.block;

import net.minecraft.SharedConstants;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.BackpackItem;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.BackpackWrapper;
import net.p3pp3rf1y.sophisticatedbackpacks.init.ModDataComponents;
import net.p3pp3rf1y.sophisticatedbackpacks.init.ModItems;
import net.p3pp3rf1y.sophisticatedbackpacks.upgrades.sleeping.SleepingBagDeployment;
import net.p3pp3rf1y.sophisticatedbackpacks.upgrades.sleeping.SleepingBagService;
import net.p3pp3rf1y.sophisticatedbackpacks.upgrades.sleeping.SleepingUpgradeItem;
import net.p3pp3rf1y.sophisticatedcore.init.ModCoreDataComponents;
import net.p3pp3rf1y.sophisticatedcore.renderdata.RenderData;
import net.p3pp3rf1y.sophisticatedstorage.client.render.DecorationTableRenderer;
import net.p3pp3rf1y.sophisticatedstorage.compat.sb.SBCompat;
import net.p3pp3rf1y.sophisticatedstorage.init.ModBlocks;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SleepingUpgradeDecorationTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		Bootstrap.validate();
		for (var item : List.of(Items.AIR, ModItems.SLEEPING_UPGRADE.get(), ModItems.SLEEPING_BAG_PREVIEW.get(), ModItems.BACKPACK.get())) {
			item.builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);
		}
		new SBCompat().setup();
	}

	@Test
	void getDecoratedPreviewStacksShowsBothFormsWhileResultRemainsUpgrade() {
		var table = new DecorationTableBlockEntity(BlockPos.ZERO, ModBlocks.DECORATION_TABLE.get().defaultBlockState());
		ItemStack upgrade = new ItemStack(ModItems.SLEEPING_UPGRADE.get());
		table.getStorageBlock().set(0, ItemResource.of(upgrade), upgrade.getCount());

		List<ItemStack> defaultPreviews = table.getDecoratedPreviewStacks();
		table.setMainColor(0xB02E26);
		List<ItemStack> dyedPreviews = table.getDecoratedPreviewStacks();
		ItemStack result = table.getResult();

		assertPreviewColors(defaultPreviews, SleepingUpgradeItem.DEFAULT_COLOR);
		assertPreviewColors(dyedPreviews, 0xB02E26);
		assertTrue(result.is(ModItems.SLEEPING_UPGRADE.get()));
		assertEquals(0xB02E26, SleepingUpgradeItem.getColor(result));
		assertFalse(table.isAccentTintActive());
		assertEquals(SleepingUpgradeItem.DEFAULT_COLOR, SleepingUpgradeItem.getColor(upgrade));
	}

	private void assertPreviewColors(List<ItemStack> previews, int color) {
		assertEquals(2, previews.size());
		assertTrue(previews.getFirst().is(ModItems.SLEEPING_BAG_PREVIEW.get()));
		assertEquals(color, SleepingUpgradeItem.getColor(previews.getFirst()));
		ItemStack backpack = previews.get(1);
		assertTrue(backpack.is(ModItems.BACKPACK.get()));
		assertEquals(BackpackWrapper.DEFAULT_MAIN_COLOR, BackpackItem.getMainColor(backpack));
		assertEquals(BackpackWrapper.DEFAULT_ACCENT_COLOR, BackpackItem.getAccentColor(backpack));
		RenderData renderData = backpack.getOrDefault(ModCoreDataComponents.RENDER_DATA, RenderData.EMPTY);
		assertTrue(SleepingBagService.hasRolledBag(renderData));
		assertEquals(color, SleepingBagService.getRenderColor(renderData));
	}

	@Test
	void getResultRefusesRecoloringDeployedUpgrade() {
		var table = new DecorationTableBlockEntity(BlockPos.ZERO, ModBlocks.DECORATION_TABLE.get().defaultBlockState());
		ItemStack upgrade = new ItemStack(ModItems.SLEEPING_UPGRADE.get());
		upgrade.set(ModDataComponents.SLEEPING_BAG_DEPLOYMENT,
				new SleepingBagDeployment(GlobalPos.of(Level.OVERWORLD, BlockPos.ZERO), BlockPos.ZERO.south(2), Direction.SOUTH, UUID.randomUUID()));
		table.getStorageBlock().set(0, ItemResource.of(upgrade), upgrade.getCount());

		table.setMainColor(0xFFFFFF);
		ItemStack result = table.getResult();

		assertFalse(table.areTintsActive());
		assertTrue(result.isEmpty());
		assertEquals(SleepingUpgradeItem.DEFAULT_COLOR, SleepingUpgradeItem.getColor(upgrade));
	}

	@Test
	void extractRenderStateKeepsFlatSleepingUpgradeInTheUntransformedContext() {
		assertResultRenderContext(false, 1 / 16f, ItemDisplayContext.NONE);
	}

	@Test
	void extractRenderStateKeepsCustomRendererInTheFixedContextEvenWithThinBounds() {
		assertResultRenderContext(true, 1 / 16f, ItemDisplayContext.FIXED);
	}

	@Test
	void extractRenderStateKeepsThreeDimensionalModelInTheFixedContext() {
		assertResultRenderContext(false, 0.5f, ItemDisplayContext.FIXED);
	}

	private static void assertResultRenderContext(boolean special, float depth, ItemDisplayContext expectedContext) {
		var table = new DecorationTableBlockEntity(BlockPos.ZERO, ModBlocks.DECORATION_TABLE.get().defaultBlockState());
		ItemStack upgrade = new ItemStack(ModItems.SLEEPING_UPGRADE.get());
		table.getStorageBlock().set(0, ItemResource.of(upgrade), upgrade.getCount());
		table.setMainColor(0xB02E26);
		ItemModelResolver models = mock(ItemModelResolver.class);
		BlockEntityRendererProvider.Context context = mock(BlockEntityRendererProvider.Context.class);
		when(context.itemModelResolver()).thenReturn(models);
		SpecialModelRenderer<?> specialRenderer = mock(SpecialModelRenderer.class);
		doAnswer(invocation -> {
			ItemStackRenderState itemState = invocation.getArgument(0);
			itemState.clear();
			ItemStackRenderState.LayerRenderState layer = itemState.newLayer();
			layer.setExtents(() -> new Vector3fc[]{new Vector3f(0, 0, 0), new Vector3f(1, 1, depth)});
			if (special) {
				layer.setupSpecialModel(specialRenderer, null);
			}
			return null;
		}).when(models).updateForTopItem(any(), any(), eq(ItemDisplayContext.NONE), isNull(), isNull(), eq(0));
		DecorationTableRenderer renderer = new DecorationTableRenderer(context);

		renderer.extractRenderState(table, renderer.createRenderState(), 0, Vec3.ZERO, null);

		verify(models).updateForTopItem(any(), argThat(result -> result.is(ModItems.SLEEPING_UPGRADE.get())), eq(expectedContext), isNull(), isNull(), eq(0));
		if (expectedContext == ItemDisplayContext.NONE) {
			verifyNoMoreInteractions(models);
		}
	}
}
