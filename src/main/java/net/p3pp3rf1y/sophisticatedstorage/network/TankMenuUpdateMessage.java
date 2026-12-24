package net.p3pp3rf1y.sophisticatedstorage.network;

import net.minecraft.client.Minecraft;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.network.NetworkEvent;
import net.p3pp3rf1y.sophisticatedstorage.common.gui.ITankMenu;

import java.util.function.Supplier;

public record TankMenuUpdateMessage(int containerId, int amount, int capacity, FluidStack rememberedFluid) {
	public static void encode(TankMenuUpdateMessage message, FriendlyByteBuf buffer) {
		buffer.writeVarInt(message.containerId);
		buffer.writeVarInt(message.amount);
		buffer.writeVarInt(message.capacity);
		message.rememberedFluid.writeToPacket(buffer);
	}

	public static TankMenuUpdateMessage decode(FriendlyByteBuf buffer) {
		return new TankMenuUpdateMessage(buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(), FluidStack.readFromPacket(buffer));
	}

	static void onMessage(TankMenuUpdateMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
		NetworkEvent.Context context = contextSupplier.get();
		context.enqueueWork(() -> {
			if (Minecraft.getInstance().player != null && Minecraft.getInstance().player.containerMenu instanceof ITankMenu menu
					&& Minecraft.getInstance().player.containerMenu.containerId == message.containerId) {
				menu.setFluidData(message.amount, message.capacity, message.rememberedFluid);
			}
		});
		context.setPacketHandled(true);
	}
}
