package net.p3pp3rf1y.sophisticatedstorage.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.fluids.SimpleFluidContent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.p3pp3rf1y.sophisticatedstorage.SophisticatedStorage;
import net.p3pp3rf1y.sophisticatedstorage.common.gui.ITankMenu;

public record TankMenuUpdatePayload(int containerId, int amount, int capacity, SimpleFluidContent rememberedFluid) implements CustomPacketPayload {
	public static final Type<TankMenuUpdatePayload> TYPE = new Type<>(SophisticatedStorage.getIdentifier("tank_menu_update"));
	public static final StreamCodec<RegistryFriendlyByteBuf, TankMenuUpdatePayload> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT,
			TankMenuUpdatePayload::containerId, ByteBufCodecs.VAR_INT, TankMenuUpdatePayload::amount, ByteBufCodecs.VAR_INT, TankMenuUpdatePayload::capacity,
			SimpleFluidContent.STREAM_CODEC, TankMenuUpdatePayload::rememberedFluid, TankMenuUpdatePayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}

	public static void handlePayload(TankMenuUpdatePayload payload, IPayloadContext context) {
		if (context.player().containerMenu instanceof ITankMenu menu && context.player().containerMenu.containerId == payload.containerId) {
			menu.setFluidData(payload.amount, payload.capacity, payload.rememberedFluid);
		}
	}
}
