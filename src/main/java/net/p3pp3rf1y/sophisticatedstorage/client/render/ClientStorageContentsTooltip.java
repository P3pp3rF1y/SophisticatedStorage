package net.p3pp3rf1y.sophisticatedstorage.client.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.p3pp3rf1y.sophisticatedcore.api.IStorageWrapper;
import net.p3pp3rf1y.sophisticatedcore.client.render.ClientStorageContentsTooltipBase;
import net.p3pp3rf1y.sophisticatedcore.init.ModCoreDataComponents;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.ClientLinkedStorageContents;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointData;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.RequestLinkedStorageContentsPayload;
import net.p3pp3rf1y.sophisticatedcore.network.ItemStackReference;
import net.p3pp3rf1y.sophisticatedstorage.block.ItemContentsStorage;
import net.p3pp3rf1y.sophisticatedstorage.block.StorageBlockEntity;
import net.p3pp3rf1y.sophisticatedstorage.item.LinkedStorageTooltip;
import net.p3pp3rf1y.sophisticatedstorage.item.StorageContentsTooltip;
import net.p3pp3rf1y.sophisticatedstorage.item.StorageItemClient;
import net.p3pp3rf1y.sophisticatedstorage.network.RequestStorageContentsPayload;

import javax.annotation.Nullable;

import java.util.Optional;
import java.util.UUID;

public class ClientStorageContentsTooltip extends ClientStorageContentsTooltipBase {
	@Nullable
	private static IStorageWrapper activePreview;
	@Nullable
	private IStorageWrapper preview;
	@Nullable
	private IStorageWrapper pendingPreview;
	private final ItemStack storageItem;
	private final ItemStack contextStack;
	@Nullable
	private final ClientLinkedStorageTooltip linkedStorageTooltip;

	public static void onWorldLoad(LevelEvent.Load event) {
		if (!event.getLevel().isClientSide()) {
			return;
		}
		StorageItemClient.clearPreviews();
		ItemContentsStorage.clearClientContents();
		activePreview = null;
		refreshContents();
		ClientLinkedStorageContents.clear();
		lastRequestTime = 0;
	}

	@Override
	public void extractImage(Font font, int x, int y, int w, int h, GuiGraphicsExtractor graphics) {
		if (linkedStorageTooltip != null) {
			linkedStorageTooltip.extractImage(font, x, y, w, h, graphics);
			y += linkedStorageTooltip.getHeight(font);
		}
		extractTooltip(font, x, y, graphics);
	}

	@Override
	protected IStorageWrapper getTooltipStorageWrapper() {
		preview = pendingPreview == null ? StorageItemClient.getPreview(Minecraft.getInstance().level.registryAccess(), storageItem) : pendingPreview;
		pendingPreview = null;
		if (activePreview != preview) {
			activePreview = preview;
			refreshContents();
		}
		return preview;
	}

	@Override
	protected boolean isTooltipStorageWrapperStale() {
		pendingPreview = StorageItemClient.getPreview(Minecraft.getInstance().level.registryAccess(), storageItem);
		return preview != activePreview || preview != pendingPreview;
	}

	@Override
	protected void refreshTooltipStorageWrapper(IStorageWrapper wrapper) {
		// Keep initialized snapshot handlers when only the tooltip layout changes.
	}

	public ClientStorageContentsTooltip(StorageContentsTooltip tooltip) {
		storageItem = tooltip.getStorageItem();
		contextStack = tooltip.contextStack();
		LinkedStorageTooltip linkedStorageTooltip = tooltip.linkedStorageTooltip();
		this.linkedStorageTooltip = linkedStorageTooltip == null ? null : new ClientLinkedStorageTooltip(linkedStorageTooltip);
	}

	@Override
	public int getWidth(Font font) {
		return linkedStorageTooltip == null ? super.getWidth(font) : Math.max(super.getWidth(font), linkedStorageTooltip.getWidth(font));
	}

	@Override
	public int getHeight(Font font) {
		return super.getHeight(font) + (linkedStorageTooltip == null ? 0 : linkedStorageTooltip.getHeight(font));
	}

	@Override
	protected Optional<UUID> getContentsRequestUuid(IStorageWrapper wrapper) {
		return StorageBlockEntity.getLinkedStorageEndpointData(storageItem).map(LinkedStorageEndpointData::groupId)
				.or(() -> Optional.ofNullable(storageItem.get(ModCoreDataComponents.STORAGE_UUID)));
	}

	@Override
	protected boolean usesGroupRequestTiming() {
		return StorageBlockEntity.getLinkedStorageEndpointData(storageItem).isPresent();
	}

	@Override
	protected boolean shouldRequestContents(UUID requestUuid, long gameTime) {
		return usesGroupRequestTiming()
				? ClientLinkedStorageContents.shouldRequestSnapshot(requestUuid, gameTime)
				: super.shouldRequestContents(requestUuid, gameTime);
	}

	@Override
	protected void sendInventorySyncRequest(UUID uuid) {
		if (Minecraft.getInstance().player == null) {
			return;
		}
		ItemStackReference.find(Minecraft.getInstance().player, contextStack)
				.ifPresent(reference -> StorageBlockEntity.getLinkedStorageEndpointData(storageItem).ifPresentOrElse(
						endpoint -> ClientPacketDistributor.sendToServer(new RequestLinkedStorageContentsPayload(endpoint.groupId(),
								ClientLinkedStorageContents.getRevision(endpoint.groupId()).orElse(-1L), reference)),
						() -> ClientPacketDistributor.sendToServer(new RequestStorageContentsPayload(uuid, reference))));
	}
}
