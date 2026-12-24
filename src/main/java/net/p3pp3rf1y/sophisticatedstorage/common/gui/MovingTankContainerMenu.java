package net.p3pp3rf1y.sophisticatedstorage.common.gui;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.SimpleFluidContent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.p3pp3rf1y.sophisticatedcore.api.IStorageWrapper;
import net.p3pp3rf1y.sophisticatedcore.common.gui.ISyncedContainer;
import net.p3pp3rf1y.sophisticatedcore.common.gui.SlotSuppliedHandler;
import net.p3pp3rf1y.sophisticatedcore.common.gui.StorageContainerMenuBase;
import net.p3pp3rf1y.sophisticatedcore.init.ModCoreDataComponents;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.ClientLinkedStorageContents;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.ILinkedStorageVirtualHost;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointData;
import net.p3pp3rf1y.sophisticatedcore.upgrades.tank.TankUpgradeContainer;
import net.p3pp3rf1y.sophisticatedcore.util.NoopStorageWrapper;
import net.p3pp3rf1y.sophisticatedstorage.block.TankItemStorageWrapper;
import net.p3pp3rf1y.sophisticatedstorage.block.TankStorageWrapper;
import net.p3pp3rf1y.sophisticatedstorage.init.ModDataComponents;
import net.p3pp3rf1y.sophisticatedstorage.network.TankMenuUpdatePayload;
import net.p3pp3rf1y.sophisticatedstorage.settings.FluidMemorySettingsCategory;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

public class MovingTankContainerMenu extends StorageContainerMenuBase<IStorageWrapper> implements ITankMenu, ISyncedContainer {
	private static final String CONTAINER_ACTION = "tankContainer";
	private final Entity entity;
	private final Supplier<ItemStack> stack;
	private final BooleanSupplier valid;
	private final Supplier<IStorageWrapper> wrapper;
	private final ItemStack openedStack;
	private ItemStack lastStack;
	private int amount;
	private int capacity;
	private int lastAmount = -1;
	private int lastCapacity = -1;
	private SimpleFluidContent rememberedFluid = SimpleFluidContent.EMPTY;

	public MovingTankContainerMenu(MenuType<?> type, int id, Player player, Entity entity, Supplier<IStorageWrapper> wrapper, Supplier<ItemStack> stack,
			BooleanSupplier valid) {
		this(type, id, player, entity, wrapper, stack, valid, List.of());
	}

	public MovingTankContainerMenu(MenuType<?> type, int id, Player player, Entity entity, Supplier<IStorageWrapper> wrapper, Supplier<ItemStack> stack,
			BooleanSupplier valid, List<Slot> extraSlots) {
		super(type, id, player, wrapper.get(), NoopStorageWrapper.INSTANCE, -1, false, createSlots(wrapper.get(), extraSlots));
		this.entity = entity;
		this.stack = stack;
		this.valid = valid;
		this.wrapper = wrapper;
		openedStack = stack.get().copy();
		lastStack = stack.get().copy();
	}

	private static List<Slot> createSlots(IStorageWrapper wrapper, List<Slot> extraSlots) {
		List<Slot> slots = new ArrayList<>();
		for (int index = 0; index < 4; index++) {
			int slot = index;
			SlotSuppliedHandler handler = new SlotSuppliedHandler(() -> ((TankStorageWrapper) wrapper).getContainerInventory(), slot, 32 + index % 2 * 21,
					58 + index / 2 * 32);
			if (index >= 2) {
				slots.add(new SlotSuppliedHandler(handler::getResourceHandler, slot, handler.x, handler.y) {
					@Override
					public boolean mayPlace(ItemStack stack) {
						return false;
					}
				});
			} else {
				slots.add(handler.setBackground(
						index == 0 ? TankUpgradeContainer.EMPTY_TANK_INPUT_SLOT_BACKGROUND : TankUpgradeContainer.EMPTY_TANK_OUTPUT_SLOT_BACKGROUND));
			}
		}
		slots.addAll(extraSlots);
		return slots;
	}

	private TankStorageWrapper tank() {
		return (TankStorageWrapper) storageWrapper;
	}

	@Override
	public Optional<Entity> getEntity() {
		return Optional.of(entity);
	}

	@Override
	public Optional<BlockPos> getBlockPosition() {
		return Optional.empty();
	}

	@Override
	public Optional<UUID> getLinkedStorageGroupId() {
		return Optional.ofNullable(stack.get().get(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT)).map(LinkedStorageEndpointData::groupId);
	}

	@Override
	public boolean stillValid(Player player) {
		return entity.isAlive()
				&& valid.getAsBoolean() && openedStack.getItem() == stack.get().getItem() && Objects
						.equals(openedStack.get(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT), stack.get().get(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT))
				&& (isClientSide() || wrapper.get() == storageWrapper);
	}

	@Override
	public FluidStack getFluid() {
		FluidStack fluid = tank().getTankFluidHandler().getFluidInTank(0);
		return isClientSide() ? fluid.copyWithAmount(amount) : fluid;
	}

	@Override
	public int getFluidAmount() {
		return isClientSide() ? amount : getFluid().getAmount();
	}

	@Override
	public int getCapacity() {
		return isClientSide() ? capacity : tank().getCapacity();
	}

	@Override
	public SimpleFluidContent getRememberedFluid() {
		return rememberedFluid;
	}

	@Override
	public void setFluidData(int amount, int capacity, SimpleFluidContent rememberedFluid) {
		this.amount = amount;
		this.capacity = capacity;
		this.rememberedFluid = rememberedFluid;
	}

	@Override
	public void interactWithFluidContainer() {
		if (isClientSide()) {
			sendToServer(data -> data.putString(ACTION_TAG, CONTAINER_ACTION));
		} else if (stillValid(player) && getCarried().getCount() <= 1) {
			tank().interactWithContainer(getCarried(), result -> {
				setCarried(result);
				if (player instanceof ServerPlayer serverPlayer) {
					serverPlayer.connection.send(new ClientboundContainerSetSlotPacket(-1, incrementStateId(), -1, result));
				}
			}, stack.get().getOrDefault(ModDataComponents.LOCKED, false));
		}
	}

	@Override
	public void handlePacket(CompoundTag data) {
		if (CONTAINER_ACTION.equals(data.getStringOr(ACTION_TAG, ""))) {
			interactWithFluidContainer();
		} else {
			super.handlePacket(data);
		}
	}

	@Override
	public void broadcastChanges() {
		super.broadcastChanges();
		if (player instanceof ServerPlayer serverPlayer) {
			int currentAmount = getFluidAmount();
			int currentCapacity = getCapacity();
			SimpleFluidContent currentMemory = tank().getSettingsHandler().getTypeCategory(FluidMemorySettingsCategory.class).getRemembered();
			if (currentAmount != lastAmount || currentCapacity != lastCapacity || !rememberedFluid.equals(currentMemory)) {
				lastAmount = currentAmount;
				lastCapacity = currentCapacity;
				rememberedFluid = currentMemory;
				PacketDistributor.sendToPlayer(serverPlayer, new TankMenuUpdatePayload(containerId, currentAmount, currentCapacity, currentMemory));
			}
		}
	}

	@Override
	public boolean detectSettingsChangeAndReload() {
		if (!isClientSide()) {
			return false;
		}
		boolean changed = getLinkedStorageGroupId().map(ClientLinkedStorageContents::removeUpdatedGroup).orElse(false);
		if (changed && storageWrapper instanceof ILinkedStorageVirtualHost host) {
			host.onLinkedStorageContentsChanged();
		}
		if (!ItemStack.isSameItemSameComponents(lastStack, stack.get())) {
			lastStack = stack.get().copy();
			if (storageWrapper instanceof TankItemStorageWrapper itemWrapper && getLinkedStorageGroupId().isEmpty()) {
				itemWrapper.refreshContents(lastStack);
			}
			changed = true;
		}
		if (changed) {
			refreshAllSlots();
			onUpgradesChanged();
		}
		return changed;
	}

	@Override
	public void openSettings() {
	}

	@Override
	protected boolean storageItemHasChanged() {
		return false;
	}
}
