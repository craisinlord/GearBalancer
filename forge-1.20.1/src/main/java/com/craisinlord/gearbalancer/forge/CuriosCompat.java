package com.craisinlord.gearbalancer.forge;

import com.craisinlord.gearbalancer.core.StatLine;
import com.craisinlord.gearbalancer.port.Ids;
import com.craisinlord.gearbalancer.rules.Hooks;
import com.craisinlord.gearbalancer.rules.RuleEngine;
import com.craisinlord.gearbalancer.scan.Reader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.EventPriority;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.event.CurioAttributeModifierEvent;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

final class CuriosCompat {
    private record Raw(Attribute attribute, AttributeModifier modifier) {
        @Override
        public boolean equals(Object other) {
            return other instanceof Raw that && attribute == that.attribute && modifier.getId().equals(that.modifier.getId()) && Objects.equals(modifier.getName(), that.modifier.getName())
                    && Double.compare(modifier.getAmount(), that.modifier.getAmount()) == 0 && modifier.getOperation() == that.modifier.getOperation();
        }

        @Override
        public int hashCode() {
            return Objects.hash(attribute, modifier.getId(), modifier.getAmount(), modifier.getOperation());
        }
    }

    private record Key(Item item, String slot, List<Raw> input) { }

    private record Added(Attribute attribute, AttributeModifier modifier) { }

    private record Result(boolean changed, List<Added> added) { }

    private record Kept(RuleEngine.Compiled compiled, Map<Key, Result> results) { }

    private static final int KEPT_INPUTS = 256;
    private static final Result UNCHANGED = new Result(false, List.of());
    private static volatile Kept kept = new Kept(null, new ConcurrentHashMap<>());

    private CuriosCompat() {
    }

    static void read(ItemStack stack, LivingEntity wearer, List<StatLine> out) {
        boolean first = true;
        for (String slot : CuriosApi.getItemStackSlots(stack, wearer.level()).keySet()) {
            SlotContext context = new SlotContext(slot, wearer, 0, false, true);
            int before = out.size();
            CuriosApi.getAttributeModifiers(context, CuriosApi.getSlotUuid(context), stack).forEach((attribute, modifier) -> out.add(Reader.line("curio:" + slot, attribute, modifier)));
            if (out.size() == before && first) out.add(new StatLine("curio:" + slot, "curio", StatLine.Op.ADD, 0, "gear_balancer:slot"));
            first = false;
        }
    }

    static boolean wear(LivingEntity wearer, String slot, ItemStack stack) {
        return CuriosApi.getCuriosInventory(wearer).map(inventory -> {
            if (inventory.getStacksHandler(slot).map(handler -> handler.getSlots() < 1).orElse(true)) return false;
            inventory.setEquippedCurio(slot, 0, stack);
            return true;
        }).orElse(false);
    }

    static void clear(LivingEntity wearer) {
        CuriosApi.getCuriosInventory(wearer).ifPresent(inventory -> inventory.getCurios().forEach((id, handler) -> {
            IDynamicStackHandler stacks = handler.getStacks();
            for (int index = 0; index < stacks.getSlots(); index++) if (!stacks.getStackInSlot(index).isEmpty()) stacks.setStackInSlot(index, ItemStack.EMPTY);
        }));
    }

    static void refresh(ServerPlayer player, boolean add) {
        CuriosApi.getCuriosInventory(player).ifPresent(inventory -> inventory.getCurios().forEach((id, handler) -> {
            IDynamicStackHandler stacks = handler.getStacks();
            for (int index = 0; index < stacks.getSlots(); index++) {
                ItemStack stack = stacks.getStackInSlot(index);
                if (stack.isEmpty()) continue;
                boolean renders = index < handler.getRenders().size() && handler.getRenders().get(index);
                SlotContext context = new SlotContext(id, player, index, false, renders);
                CuriosApi.getAttributeModifiers(context, CuriosApi.getSlotUuid(context), stack).forEach((attribute, modifier) -> RuleEngine.refit(player, attribute, modifier, add));
            }
        }));
        if (add) RuleEngine.capHealth(player);
    }

    static void listen() {
        ForgeListeners.when(Hooks.Kind.CURIOS, EventPriority.LOWEST, CurioAttributeModifierEvent.class, CuriosCompat::modify);
    }

    private static void modify(CurioAttributeModifierEvent event) {
        ItemStack stack = event.getItemStack();
        if (!RuleEngine.curioRules(stack.getItem())) return;
        String slot = event.getSlotContext().identifier();
        Kept now = kept;
        RuleEngine.Compiled compiled = RuleEngine.current();
        if (now.compiled() != compiled) kept = now = new Kept(compiled, new ConcurrentHashMap<>());
        List<Raw> input = new ArrayList<>(event.getModifiers().size());
        event.getModifiers().forEach((attribute, modifier) -> input.add(new Raw(attribute, modifier)));
        Key key = new Key(stack.getItem(), slot, input);
        Result result = now.results().get(key);
        if (result == null) {
            result = result(stack, slot, input);
            if (now.results().size() >= KEPT_INPUTS) now.results().clear();
            now.results().put(key, result);
        }
        if (!result.changed()) return;
        event.clearModifiers();
        for (Added added : result.added()) event.addModifier(added.attribute(), added.modifier());
    }

    private static Result result(ItemStack stack, String slot, List<Raw> input) {
        List<StatLine> lines = new ArrayList<>(input.size());
        for (Raw raw : input) lines.add(Reader.line("curio:" + slot, raw.attribute(), raw.modifier()));
        List<StatLine> out = RuleEngine.modifyCurio(stack, slot, lines);
        if (out == null) return UNCHANGED;
        List<Added> added = new ArrayList<>(out.size());
        for (StatLine line : out) {
            Attribute attribute = RuleEngine.holder(line.attribute());
            if (attribute != null) added.add(new Added(attribute, Ids.modifier(line.modifierId(), line.amount(), RuleEngine.operation(line.op()))));
        }
        return new Result(true, List.copyOf(added));
    }
}
