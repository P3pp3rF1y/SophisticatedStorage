package net.p3pp3rf1y.sophisticatedstorage.block;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import net.p3pp3rf1y.sophisticatedcore.init.ModCoreDataComponents;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.ClientLinkedStorageContents;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointData;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointRole;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.RequestLinkedStorageContentsPayload;
import net.p3pp3rf1y.sophisticatedstorage.init.ModBlocks;
import net.p3pp3rf1y.sophisticatedstorage.item.LinkedStorageTooltip;
import net.p3pp3rf1y.sophisticatedstorage.item.StorageItemClient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TankLinkedItemTooltipTest {
	@BeforeAll
	static void bootstrap() throws ReflectiveOperationException {
		StorageLinkedCapabilitiesTest.bootstrapMinecraft();
	}

	@AfterAll
	static void clearConfig() {
		StorageLinkedCapabilitiesTest.clearConfig();
	}

	@BeforeEach
	void clearContentsBeforeTest() {
		ClientLinkedStorageContents.clear();
	}

	@AfterEach
	void clearContents() {
		ClientLinkedStorageContents.clear();
	}

	@Test
	void getLinkedStorageTooltipImageRequestsContentsBeforeAnySecondaryExists() {
		UUID groupId = UUID.randomUUID();
		ItemStack tank = createLinkedTank(groupId);
		Minecraft minecraft = mockMinecraft();
		try (var client = mockStatic(Minecraft.class); var packets = mockStatic(PacketDistributor.class)) {
			client.when(Minecraft::getInstance).thenReturn(minecraft);

			TooltipComponent tooltip = StorageItemClient.getLinkedStorageTooltipImage(tank);

			assertEquals(new LinkedStorageTooltip(LinkedStorageEndpointRole.PRIMARY, groupId), tooltip);
			packets.verify(() -> PacketDistributor.sendToServer(new RequestLinkedStorageContentsPayload(groupId, -1L)));
			assertTrue(ClientLinkedStorageContents.getRevision(groupId).isEmpty());
		}
	}

	@Test
	void getLinkedStorageTooltipImageRequestsContentsWithCachedRevision() {
		UUID groupId = UUID.randomUUID();
		ItemStack tank = createLinkedTank(groupId);
		Minecraft minecraft = mockMinecraft();
		long knownRevision = 7L;
		ClientLinkedStorageContents.updateContents(groupId, knownRevision, new CompoundTag(), Component.empty(), 0, 0, 0);
		try (var client = mockStatic(Minecraft.class); var packets = mockStatic(PacketDistributor.class)) {
			client.when(Minecraft::getInstance).thenReturn(minecraft);

			StorageItemClient.getLinkedStorageTooltipImage(tank);

			packets.verify(() -> PacketDistributor.sendToServer(new RequestLinkedStorageContentsPayload(groupId, knownRevision)));
			assertEquals(knownRevision, ClientLinkedStorageContents.getRevision(groupId).orElseThrow());
		}
	}

	private static ItemStack createLinkedTank(UUID groupId) {
		ItemStack tank = new ItemStack(ModBlocks.GOLD_TANK_ITEM.get());
		tank.set(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT, new LinkedStorageEndpointData(groupId, UUID.randomUUID()));
		tank.set(ModCoreDataComponents.LINKED_STORAGE_PRIMARY_ENDPOINT, true);
		return tank;
	}

	private static Minecraft mockMinecraft() {
		Minecraft minecraft = mock(Minecraft.class);
		LocalPlayer player = mock(LocalPlayer.class);
		ClientLevel level = mock(ClientLevel.class);
		minecraft.player = player;
		when(player.level()).thenReturn(level);
		return minecraft;
	}
}
