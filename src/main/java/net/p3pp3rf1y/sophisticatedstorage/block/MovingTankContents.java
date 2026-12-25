package net.p3pp3rf1y.sophisticatedstorage.block;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.SimpleFluidContent;
import net.p3pp3rf1y.sophisticatedcore.api.IStorageWrapper;
import net.p3pp3rf1y.sophisticatedcore.init.ModCoreDataComponents;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointData;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageGroupManager;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageGroupsSavedData;
import net.p3pp3rf1y.sophisticatedcore.upgrades.UpgradeHandler;
import net.p3pp3rf1y.sophisticatedstorage.init.ModDataComponents;

import java.util.UUID;
import java.util.stream.IntStream;

public final class MovingTankContents {
	private MovingTankContents() {
	}

	public static ItemStack snapshot(TankBlockEntity primary) {
		ItemStack snapshot = primary.createPackedStack();
		if (!primary.isLinkedStorage() || snapshot.getOrDefault(ModCoreDataComponents.LINKED_STORAGE_PRIMARY_ENDPOINT, false)) {
			snapshotContents(snapshot, primary.getStorageWrapper());
		}
		return snapshot;
	}

	public static ItemStack snapshotContents(ItemStack snapshot, IStorageWrapper wrapper) {
		TankStorageWrapper tank = (TankStorageWrapper) wrapper;
		while (tank.getLinkedStorage().isPresent()) {
			tank = (TankStorageWrapper) tank.getLinkedStorage().orElseThrow();
		}
		UpgradeHandler upgrades = tank.getUpgradeHandler();
		TankItemContents.write(snapshot, tank.partitionContents(tank.getTankFluidHandler().getFluidInTank(0),
				IntStream.range(0, upgrades.size()).mapToObj(slot -> upgrades.getStackInSlot(slot).copy()).toList(), true));
		return snapshot;
	}

	public static ItemStack slice(ItemStack snapshot, int firstSegment, int height) {
		int originalHeight = snapshot.getOrDefault(ModDataComponents.TANK_HEIGHT, 1);
		if (firstSegment < 0 || height < 1 || firstSegment + height > originalHeight) {
			throw new IllegalArgumentException("Tank slice is outside the original column");
		}
		if (firstSegment == 0 && height == originalHeight) {
			return snapshot.copy();
		}
		ItemStack localSnapshot = snapshot.copy();
		localSnapshot.remove(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT);
		localSnapshot.remove(ModCoreDataComponents.LINKED_STORAGE_PRIMARY_ENDPOINT);
		TankItemStorageWrapper original = new TankItemStorageWrapper(localSnapshot);
		FluidStack fluid = original.getTankFluidHandler().getFluidInTank(0);
		int retainedAmount = Math.min(fluid.getAmount(), original.getCapacity());
		int amount = 0;
		boolean gaseous = !fluid.isEmpty() && fluid.typeHolder().is(Tags.Fluids.LIGHTER_THAN_AIR);
		for (int segment = firstSegment; segment < firstSegment + height; segment++) {
			amount += TankFluidPartition.split(originalHeight, segment, original.getCapacity(), retainedAmount, gaseous).dropped();
		}
		ItemStack result = snapshot.copy();
		result.set(ModDataComponents.TANK_HEIGHT, height);
		if (firstSegment != 0) {
			TankItemContents.clearContents(result);
			result.remove(ModDataComponents.TANK_FLUID_MEMORY);
			result.remove(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT);
			result.remove(ModCoreDataComponents.LINKED_STORAGE_PRIMARY_ENDPOINT);
			result.set(ModCoreDataComponents.STORAGE_UUID, UUID.randomUUID());
		}
		ItemStack capacityStack = result.copy();
		capacityStack.remove(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT);
		capacityStack.remove(ModCoreDataComponents.LINKED_STORAGE_PRIMARY_ENDPOINT);
		int capacity = new TankItemStorageWrapper(capacityStack).getCapacity();
		if (amount == 0) {
			result.remove(ModCoreDataComponents.FLUID_CONTENTS);
		} else {
			result.set(ModCoreDataComponents.FLUID_CONTENTS, SimpleFluidContent.copyOf(fluid.copyWithAmount(Math.min(amount, capacity))));
		}
		return result;
	}

	public static void commitLinkedSlice(ServerLevel level, ItemStack slice) {
		LinkedStorageEndpointData endpoint = slice.get(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT);
		if (endpoint == null) {
			return;
		}
		LinkedStorageGroupManager manager = LinkedStorageGroupsSavedData.get(level).manager();
		if (manager.isPrimaryEndpoint(endpoint.groupId(), endpoint.endpointId())) {
			manager.resolveVirtualHost(endpoint, false).filter(TankLinkedStorageHostWrapper.class::isInstance).map(TankLinkedStorageHostWrapper.class::cast)
					.ifPresent(host -> {
						FluidStack fluid = slice.getOrDefault(ModCoreDataComponents.FLUID_CONTENTS, SimpleFluidContent.EMPTY).copy();
						host.applyPartition(host.partitionContents(fluid, IntStream.range(0, host.getUpgradeHandler().size())
								.mapToObj(slot -> host.getUpgradeHandler().getStackInSlot(slot).copy()).toList(), true));
					});
			TankItemLinkedStorageEndpointAdapter.synchronizePrimaryCarrier(level, slice);
		}
		TankItemContents.clearContents(slice);
		slice.remove(ModDataComponents.TANK_FLUID_MEMORY);
	}
}
