package net.p3pp3rf1y.sophisticatedstorage.network;

import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.p3pp3rf1y.sophisticatedcore.inventory.ContainerContents;
import net.p3pp3rf1y.sophisticatedcore.inventory.StorageWrapperRepository;
import net.p3pp3rf1y.sophisticatedcore.util.NoopStorageWrapper;
import net.p3pp3rf1y.sophisticatedstorage.SophisticatedStorage;
import net.p3pp3rf1y.sophisticatedstorage.block.ItemContentsStorage;

import java.util.UUID;

public record StorageContentsPayload(UUID shulkerBoxUuid, ContainerContents contents) implements CustomPacketPayload {
	public static final Type<StorageContentsPayload> TYPE = new Type<>(SophisticatedStorage.getIdentifier("storage_contents"));
	public static final StreamCodec<RegistryFriendlyByteBuf, StorageContentsPayload> STREAM_CODEC = StreamCodec.composite(UUIDUtil.STREAM_CODEC,
			StorageContentsPayload::shulkerBoxUuid, ContainerContents.STREAM_CODEC, StorageContentsPayload::contents, StorageContentsPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}

	public static void handlePayload(StorageContentsPayload payload, IPayloadContext context) {
		if (ItemContentsStorage.get().setContentsIfChanged(payload.shulkerBoxUuid, payload.contents)) {
			StorageWrapperRepository.invalidateStorageWrapperContents(payload.shulkerBoxUuid, NoopStorageWrapper.INSTANCE);
		}
	}
}
