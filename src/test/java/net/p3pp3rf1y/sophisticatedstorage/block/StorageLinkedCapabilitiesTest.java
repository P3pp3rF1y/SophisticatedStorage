package net.p3pp3rf1y.sophisticatedstorage.block;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.fml.ModList;
import net.neoforged.fml.config.ConfigTracker;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.p3pp3rf1y.sophisticatedcore.api.IStorageFluidHandler;
import net.p3pp3rf1y.sophisticatedcore.api.IStorageWrapper;
import net.p3pp3rf1y.sophisticatedcore.inventory.InventoryHandler;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointData;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageGroupManager;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageGroupsSavedData;
import net.p3pp3rf1y.sophisticatedcore.renderdata.RenderData;
import net.p3pp3rf1y.sophisticatedcore.renderdata.TankPosition;
import net.p3pp3rf1y.sophisticatedstorage.Config;
import net.p3pp3rf1y.sophisticatedstorage.SophisticatedStorage;
import net.p3pp3rf1y.sophisticatedstorage.init.ModBlocks;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class StorageLinkedCapabilitiesTest {
	private static @Nullable ConfigTracker serverConfig;
	private static @Nullable ConfigTracker commonConfig;

	@BeforeAll
	static void bootstrapMinecraft() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		TankFluidTagFixture.initializeVanillaTagsIfAbsent();
		if (!Config.SERVER_SPEC.isLoaded()) {
			serverConfig = loadConfig(Config.SERVER_SPEC);
		}
		if (!Config.COMMON_SPEC.isLoaded()) {
			commonConfig = loadConfig(Config.COMMON_SPEC);
		}
	}

	private static ConfigTracker loadConfig(ModConfigSpec spec) {
		ConfigTracker tracker = new ConfigTracker();
		tracker.registerConfig(ModConfig.Type.SYNCED, spec, ModList.get().getModContainerById(SophisticatedStorage.MOD_ID).orElseThrow());
		tracker.loadDefaultSyncedConfigs();
		return tracker;
	}

	@AfterAll
	static void clearConfig() {
		try {
			if (serverConfig != null) {
				serverConfig.unloadConfigs(ModConfig.Type.SYNCED);
				serverConfig = null;
			}
		} finally {
			if (commonConfig != null) {
				commonConfig.unloadConfigs(ModConfig.Type.SYNCED);
				commonConfig = null;
			}
		}
	}

	@Test
	void canonicalFluidAndEnergyHandlersAreSharedAcrossPlacedEndpoints() {
		IStorageWrapper host = mock(IStorageWrapper.class);
		when(host.getInventoryHandler()).thenReturn(mock(InventoryHandler.class));
		IStorageFluidHandler fluid = mock(IStorageFluidHandler.class);
		EnergyHandler energy = mock(EnergyHandler.class);
		when(host.getFluidHandler()).thenReturn(Optional.of(fluid));
		when(host.getEnergyHandler()).thenReturn(Optional.of(energy));
		StorageWrapper first = wrapper();
		StorageWrapper second = wrapper();
		first.setLinkedStorage(host);
		second.setLinkedStorage(host);

		assertSame(fluid, first.getFluidHandler().orElseThrow());
		assertSame(first.getFluidHandler().orElseThrow(), second.getFluidHandler().orElseThrow());
		assertSame(energy, first.getEnergyHandler().orElseThrow());
		assertSame(first.getEnergyHandler().orElseThrow(), second.getEnergyHandler().orElseThrow());
	}

	@Test
	void canonicalHandlerReplacementInvalidatesOnceNotForOrdinaryUpdates() {
		IStorageWrapper host = mock(IStorageWrapper.class);
		when(host.getInventoryHandler()).thenReturn(mock(InventoryHandler.class));
		StorageWrapper endpoint = wrapper();
		AtomicInteger invalidations = new AtomicInteger();
		endpoint.setUpgradeCachesInvalidatedHandler(invalidations::incrementAndGet);
		endpoint.setLinkedStorage(host);
		endpoint.onContentsUpdated();
		int afterBinding = invalidations.get();
		when(host.getFluidHandler()).thenReturn(Optional.of(mock(IStorageFluidHandler.class)));
		when(host.getEnergyHandler()).thenReturn(Optional.of(mock(EnergyHandler.class)));
		endpoint.onContentsUpdated();
		endpoint.onContentsUpdated();
		assertEquals(afterBinding + 1, invalidations.get());
		endpoint.setLinkedStorage(null);
		assertEquals(afterBinding + 2, invalidations.get());
	}

	@Test
	void subscribedGroupNotificationInvalidatesOnlyWhenCanonicalHandlerIdentityChanges() {
		BarrelBlockEntity block = new BarrelBlockEntity(BlockPos.ZERO, ModBlocks.BARREL.get().defaultBlockState());
		ServerLevel level = mock(ServerLevel.class);
		block.setLevel(level);
		when(level.players()).thenReturn(List.of());
		LinkedStorageGroupsSavedData savedData = mock(LinkedStorageGroupsSavedData.class);
		LinkedStorageGroupManager manager = mock(LinkedStorageGroupManager.class);
		when(savedData.manager()).thenReturn(manager);
		UUID groupId = UUID.randomUUID();
		LinkedStorageEndpointData endpoint = new LinkedStorageEndpointData(groupId, UUID.randomUUID());
		IStorageWrapper host = mock(IStorageWrapper.class,
				withSettings().extraInterfaces(net.p3pp3rf1y.sophisticatedcore.linkedstorage.ILinkedStorageVirtualHost.class));
		when(host.getInventoryHandler()).thenReturn(mock(InventoryHandler.class));
		when(host.getUpgradeHandler()).thenReturn(mock(net.p3pp3rf1y.sophisticatedcore.upgrades.UpgradeHandler.class));
		when(host.getRenderDataHandler()).thenReturn(mock(net.p3pp3rf1y.sophisticatedcore.renderdata.RenderDataHandler.class));
		when(host.getRenderDataHandler().getData()).thenReturn(new RenderData());
		when(manager.resolveVirtualHost(endpoint, false))
				.thenReturn(Optional.of((net.p3pp3rf1y.sophisticatedcore.linkedstorage.ILinkedStorageVirtualHost) host));
		AtomicReference<Runnable> groupChange = new AtomicReference<>();
		when(manager.subscribeToGroupChanges(eq(groupId), any())).thenAnswer(invocation -> {
			groupChange.set(invocation.getArgument(1));
			return (Runnable) () -> {
			};
		});
		when(manager.subscribeToRootContentsReplacements(eq(groupId), any())).thenReturn(() -> {
		});
		AtomicInteger invalidations = new AtomicInteger();
		block.getStorageWrapper().setUpgradeCachesInvalidatedHandler(invalidations::incrementAndGet);
		try (MockedStatic<LinkedStorageGroupsSavedData> groups = mockStatic(LinkedStorageGroupsSavedData.class)) {
			groups.when(() -> LinkedStorageGroupsSavedData.get(level)).thenReturn(savedData);
			assertTrue(block.bindLinkedStorage(level, endpoint));
			int afterBinding = invalidations.get();
			groupChange.get().run();
			assertEquals(afterBinding, invalidations.get());
			when(host.getFluidHandler()).thenReturn(Optional.of(mock(IStorageFluidHandler.class)));
			groupChange.get().run();
			assertEquals(afterBinding + 1, invalidations.get());
			groupChange.get().run();
			assertEquals(afterBinding + 1, invalidations.get());
		}
	}

	@Test
	void unlinkedPackedAndRemovedPlacedStorageNeverResolvesNonItemHandlers() {
		ServerLevel level = mock(ServerLevel.class);
		BarrelBlockEntity block = new BarrelBlockEntity(BlockPos.ZERO, ModBlocks.BARREL.get().defaultBlockState());
		block.setLevel(level);
		assertNull(block.getExternalFluidHandler(Direction.UP));
		assertNull(block.getExternalEnergyHandler(null));
		block.setPacked(true);
		assertNull(block.getExternalFluidHandler(null));
		assertNull(block.getExternalEnergyHandler(Direction.DOWN));
		block.setRemoved();
		assertNull(block.getExternalFluidHandler(Direction.UP));
		verify(level, never()).getDataStorage();
	}

	@Test
	void canonicalLayoutProjectsToEveryEndpointWithoutChangingLocalLayout() {
		IStorageWrapper host = mock(IStorageWrapper.class);
		when(host.getInventoryHandler()).thenReturn(mock(InventoryHandler.class));
		AtomicInteger columns = new AtomicInteger(4);
		when(host.getColumnsTaken()).thenAnswer(invocation -> columns.get());
		doAnswer(invocation -> {
			columns.set(invocation.getArgument(0));
			return null;
		}).when(host).setColumnsTaken(anyInt(), anyBoolean());
		StorageWrapper first = wrapper();
		StorageWrapper second = wrapper();
		first.setColumnsTaken(1, false);
		first.setLinkedStorage(host);
		second.setLinkedStorage(host);
		assertEquals(4, first.getColumnsTaken());
		assertEquals(4, second.getColumnsTaken());
		first.setColumnsTaken(2, true);
		assertEquals(2, second.getColumnsTaken());
		first.setLinkedStorage(null);
		assertEquals(1, first.getColumnsTaken());
	}

	@Test
	void localPhysicalRenderDoesNotPersistCanonicalTankOrBatteryProjection() {
		StorageWrapper endpoint = wrapper();
		RenderData canonical = new RenderData()
				.withTank(TankPosition.LEFT, new RenderData.TankRenderData((net.neoforged.neoforge.fluids.FluidStackTemplate) null, 0.5f))
				.withBattery(new RenderData.BatteryRenderData(0.7f));
		endpoint.synchronizeLinkedRenderInfo(canonical);
		assertTrue(endpoint.getRenderDataHandler().getData().tanks().isEmpty());
		assertTrue(endpoint.getRenderDataHandler().getData().battery().isEmpty());
		assertFalse(canonical.tanks().isEmpty());
	}

	private static StorageWrapper wrapper() {
		return new BarrelBlockEntity(BlockPos.ZERO, ModBlocks.BARREL.get().defaultBlockState()).getStorageWrapper();
	}
}
