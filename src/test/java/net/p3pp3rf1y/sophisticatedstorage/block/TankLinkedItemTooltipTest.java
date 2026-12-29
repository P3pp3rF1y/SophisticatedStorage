package net.p3pp3rf1y.sophisticatedstorage.block;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.ListenerList;
import net.minecraftforge.eventbus.api.EventListenerHelper;
import net.minecraftforge.network.simple.SimpleChannel;
import net.p3pp3rf1y.sophisticatedcore.SophisticatedCore;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.*;
import net.p3pp3rf1y.sophisticatedcore.network.PacketHandler;
import net.p3pp3rf1y.sophisticatedcore.network.RequestLinkedStorageContentsMessage;
import net.p3pp3rf1y.sophisticatedstorage.init.ModBlocks;
import net.p3pp3rf1y.sophisticatedstorage.item.LinkedStorageTooltip;
import net.p3pp3rf1y.sophisticatedstorage.item.StorageItemClient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TankLinkedItemTooltipTest {
	private Field channelField;
	private SimpleChannel originalChannel;
	private SimpleChannel packets;

	@BeforeAll
	static void bootstrap() {
		StorageTankTestBootstrap.bootstrapMinecraft();
	}

	@AfterAll
	static void clearConfig() {
		StorageTankTestBootstrap.clearConfig();
	}

	@BeforeEach
	void setUp() throws ReflectiveOperationException {
		ClientLinkedStorageContents.clear();
		// Forge sends through the singleton's instance channel rather than a static distributor.
		channelField = PacketHandler.class.getDeclaredField("networkWrapper");
		channelField.setAccessible(true);
		try (var core = mockStatic(SophisticatedCore.class); var listeners = mockStatic(EventListenerHelper.class)) {
			core.when(SophisticatedCore::getNetworkProtocolVersion).thenReturn("test");
			// Forge normally transforms network event constructors before the channel registers listeners.
			Map<Class<?>, ListenerList> networkListeners = new HashMap<>();
			listeners.when(() -> EventListenerHelper.getListenerList(any()))
					.thenAnswer(invocation -> networkListeners.computeIfAbsent(invocation.getArgument(0), event -> new ListenerList()));
			originalChannel = (SimpleChannel) channelField.get(PacketHandler.INSTANCE);
		}
		packets = mock(SimpleChannel.class);
		channelField.set(PacketHandler.INSTANCE, packets);
	}

	@AfterEach
	void clearContents() throws ReflectiveOperationException {
		ClientLinkedStorageContents.clear();
		if (originalChannel != null) {
			channelField.set(PacketHandler.INSTANCE, originalChannel);
		}
	}

	@Test
	void getLinkedStorageTooltipImageRequestsContentsBeforeAnySecondaryExists() {
		UUID groupId = UUID.randomUUID();
		ItemStack tank = createLinkedTank(groupId);
		Minecraft minecraft = mockMinecraft();
		try (var client = mockStatic(Minecraft.class)) {
			client.when(Minecraft::getInstance).thenReturn(minecraft);

			TooltipComponent tooltip = StorageItemClient.getLinkedStorageTooltipImage(tank);

			assertEquals(new LinkedStorageTooltip(LinkedStorageEndpointRole.PRIMARY, groupId), tooltip);
			verify(packets).sendToServer(new RequestLinkedStorageContentsMessage(groupId, -1L));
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
		try (var client = mockStatic(Minecraft.class)) {
			client.when(Minecraft::getInstance).thenReturn(minecraft);

			StorageItemClient.getLinkedStorageTooltipImage(tank);

			verify(packets).sendToServer(new RequestLinkedStorageContentsMessage(groupId, knownRevision));
			assertEquals(knownRevision, ClientLinkedStorageContents.getRevision(groupId).orElseThrow());
		}
	}

	private static ItemStack createLinkedTank(UUID groupId) {
		ItemStack tank = new ItemStack(ModBlocks.GOLD_TANK_ITEM.get());
		LinkedStorageStackData.setEndpoint(tank, new LinkedStorageEndpointData(groupId, UUID.randomUUID()));
		LinkedStorageStackData.setPrimaryEndpoint(tank, true);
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
