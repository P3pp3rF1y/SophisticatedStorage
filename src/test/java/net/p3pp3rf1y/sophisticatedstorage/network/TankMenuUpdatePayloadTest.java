package net.p3pp3rf1y.sophisticatedstorage.network;

import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.SimpleFluidContent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.p3pp3rf1y.sophisticatedstorage.common.gui.TankContainerMenu;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TankMenuUpdatePayloadTest {
	@ParameterizedTest
	@CsvSource({"0,0,0,3", "1,127,128,4", "128,16384,2097152,9", "-1,-1,-1,15", "2147483647,0,0,7", "0,2147483647,-2147483648,11"})
	void codecRoundTripsThreeIndependentVarIntsAndEmptyMemory(int containerId, int amount, int capacity, int expectedVarIntBytes) {
		TankMenuUpdatePayload payload = new TankMenuUpdatePayload(containerId, amount, capacity, SimpleFluidContent.EMPTY);
		assertCodecRoundTrip(payload, expectedVarIntBytes + 1);
	}

	@Test
	void codecRoundTripsExactRememberedFluidWhenTankIsEmpty() {
		assertCodecRoundTrip(new TankMenuUpdatePayload(1, 0, 64000, rememberedWater()), -1);
	}

	private static void assertCodecRoundTrip(TankMenuUpdatePayload payload, int expectedBytes) {
		RegistryFriendlyByteBuf bytes = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
		try {
			TankMenuUpdatePayload.STREAM_CODEC.encode(bytes, payload);
			if (expectedBytes >= 0) {
				assertEquals(expectedBytes, bytes.readableBytes());
			}
			assertEquals(payload, TankMenuUpdatePayload.STREAM_CODEC.decode(bytes));
			assertEquals(0, bytes.readableBytes());
			assertEquals(TankMenuUpdatePayload.TYPE, payload.type());
		} finally {
			bytes.release();
		}
	}

	@Test
	void onlyMatchingTankMenuReceivesFluidUpdate() {
		IPayloadContext context = mock(IPayloadContext.class);
		Player player = mock(Player.class);
		TankContainerMenu menu = mock(TankContainerMenu.class);
		player.containerMenu = menu;
		when(context.player()).thenReturn(player);
		SimpleFluidContent remembered = rememberedWater();
		TankMenuUpdatePayload.handlePayload(new TankMenuUpdatePayload(menu.containerId, 17000, 64000, remembered), context);
		verify(menu).setFluidData(17000, 64000, remembered);
		TankMenuUpdatePayload.handlePayload(new TankMenuUpdatePayload(menu.containerId + 1, 3, 4, SimpleFluidContent.EMPTY), context);
		verifyNoMoreInteractions(menu);
	}

	@Test
	void otherMenuNeverReceivesTankFluidUpdate() {
		IPayloadContext context = mock(IPayloadContext.class);
		Player player = mock(Player.class);
		player.containerMenu = mock(AbstractContainerMenu.class);
		when(context.player()).thenReturn(player);
		assertDoesNotThrow(() -> TankMenuUpdatePayload.handlePayload(new TankMenuUpdatePayload(0, 1, 2, SimpleFluidContent.EMPTY), context));
	}

	private static SimpleFluidContent rememberedWater() {
		FluidStack water = new FluidStack(Fluids.WATER, 1);
		CompoundTag identity = new CompoundTag();
		identity.putString("identity", "remembered");
		water.set(DataComponents.CUSTOM_DATA, CustomData.of(identity));
		return SimpleFluidContent.copyOf(water);
	}
}
