package com.fakeplayermanager.server;

import com.fakeplayermanager.model.FakePlayerProfile;
import com.fakeplayermanager.model.RedstoneProbeInfo;
import com.fakeplayermanager.model.WorkflowStep;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ComparatorMode;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Server-side redstone component state detector.
 * Supports Lever (POWERED), Redstone Lamp / Copper Bulb (LIT), Door / Trapdoor / FenceGate (OPEN),
 * Repeater / Comparator / PressurePlate / Button (POWERED), Redstone Wire (POWER > 0).
 * Explicitly detects NoteBlock as UNSUPPORTED_NOTE_BLOCK (cannot reliably infer machine ON/OFF state).
 */
public final class RedstoneStateDetector {
   private static final double DEFAULT_REACH = 5.0;

   private RedstoneStateDetector() {
   }

   public record GuardDecision(boolean shouldSkip, String message, RedstoneProbeInfo probe) {
   }

   /**
    * Evaluates whether a step with redstone state guard enabled should execute or skip.
    * Example: Startup lever step expects "on". If lever is ALREADY "ON", skip right-clicking so we don't turn it off!
    */
   public static GuardDecision evaluateGuard(
      MinecraftServer server, FpmServerState state, String workflowId, WorkflowStep step, ServerPlayer onlineFake
   ) {
      RedstoneProbeInfo probe = probeStepTarget(server, state, workflowId, step, onlineFake);
      String expect = step.redstoneExpectedState != null ? step.redstoneExpectedState.trim().toLowerCase() : "on";
      boolean wantOn = !"off".equals(expect);

      if (probe.isNoteBlock()) {
         return new GuardDecision(false, "检测到音符盒（无法判断开关状态）", probe);
      }
      if (!probe.isKnownBooleanState()) {
         return new GuardDecision(false, "未检测到可判断开关的红石元件（" + probe.summary + "）", probe);
      }
      if (wantOn && probe.isOn()) {
         return new GuardDecision(true, probe.blockName + "现在已经是【打开/亮起】状态", probe);
      }
      if (!wantOn && probe.isOff()) {
         return new GuardDecision(true, probe.blockName + "现在已经是【关闭/熄灭】状态", probe);
      }
      return new GuardDecision(false, probe.blockName + "当前是【" + (probe.isOn() ? "打开/亮起" : "关闭/熄灭") + "】状态", probe);
   }

   public static RedstoneProbeInfo probeStepTarget(
      MinecraftServer server, FpmServerState state, String workflowId, WorkflowStep step, ServerPlayer onlineFake
   ) {
      RedstoneProbeInfo info = new RedstoneProbeInfo();
      info.workflowId = workflowId != null ? workflowId : "";
      info.stepId = step != null && step.id != null ? step.id : "";
      if (server == null || step == null) {
         info.state = "NO_TARGET";
         info.summary = "服务端未就绪";
         return info;
      }

      ServerLevel level;
      BlockPos targetPos = null;

      if (step.redstoneUseExplicitPos) {
         String dim = (step.redstoneDimension != null && !step.redstoneDimension.isBlank())
            ? step.redstoneDimension
            : "minecraft:overworld";
         level = FpmServerManager.findLevelByIdPublic(server, dim);
         targetPos = new BlockPos(step.redstoneX, step.redstoneY, step.redstoneZ);
         info.dimension = level.dimension().identifier().toString();
      } else {
         // Raycast from online fake player OR saved profile's eye position & facing
         Vec3 eyePos = null;
         Vec3 lookVec = null;
         if (onlineFake != null) {
            level = (ServerLevel)onlineFake.level();
            eyePos = onlineFake.getEyePosition();
            lookVec = Vec3.directionFromRotation(onlineFake.getXRot(), onlineFake.getYRot());
         } else if (state != null && step.targetFakeId != null && !step.targetFakeId.isBlank()) {
            FakePlayerProfile prof = state.findProfileById(step.targetFakeId);
            if (prof == null) {
               info.state = "NO_TARGET";
               info.summary = "未找到假人档案: " + step.targetFakeId;
               return info;
            }
            level = FpmServerManager.findLevelByIdPublic(server, prof.dimension);
            // Standing player eye height = 1.62
            eyePos = new Vec3(prof.x(), prof.y() + 1.62, prof.z());
            lookVec = Vec3.directionFromRotation((float)prof.pitch, (float)prof.yaw);
         } else {
            info.state = "NO_TARGET";
            info.summary = "未绑定假人且未指定红石方块坐标";
            return info;
         }
         info.dimension = level.dimension().identifier().toString();

         BlockPos originPos = BlockPos.containing(eyePos);
         if (!level.isLoaded(originPos)) {
            info.state = "UNLOADED";
            info.summary = "目标区块未加载（假人上线后自动检测）";
            return info;
         }
         Vec3 end = eyePos.add(lookVec.scale(DEFAULT_REACH));
         BlockHitResult hit = level.clip(new ClipContext(eyePos, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, net.minecraft.world.phys.shapes.CollisionContext.empty()));
         if (hit.getType() != HitResult.Type.BLOCK) {
            info.state = "NO_TARGET";
            info.summary = "假人视线 5 格内未对准任何方块";
            return info;
         }
         targetPos = hit.getBlockPos();
      }

      return probeBlockAt(level, targetPos, info);
   }

   public static RedstoneProbeInfo probeBlockAt(ServerLevel level, BlockPos pos, RedstoneProbeInfo info) {
      info.x = pos.getX();
      info.y = pos.getY();
      info.z = pos.getZ();
      info.validPos = true;
      info.dimension = level.dimension().identifier().toString();

      if (!level.isLoaded(pos)) {
         info.state = "UNLOADED";
         info.summary = "方块所在区块未加载 (" + pos.getX() + "," + pos.getY() + "," + pos.getZ() + ")";
         return info;
      }

      BlockState bs = level.getBlockState(pos);
      Block block = bs.getBlock();
      info.blockId = BuiltInRegistries.BLOCK.getKey(block).toString();
      info.blockName = friendlyBlockName(info.blockId, block);

      // 1. Explicit NoteBlock detection (Requirement #4)
      if (block instanceof NoteBlock) {
         info.state = "UNSUPPORTED_NOTE_BLOCK";
         info.summary = "音符盒（多状态无法判断开关机，已跳过）";
         return info;
      }

      // 2. Lever / Repeater / Comparator / Pressure Plate / Button (POWERED)
      if (bs.hasProperty(BlockStateProperties.POWERED)) {
         boolean on = bs.getValue(BlockStateProperties.POWERED);
         info.state = on ? "ON" : "OFF";
         info.summary = info.blockName + " · 当前【" + (on ? "开启" : "关闭") + "】";
         return info;
      }

      // 3. Redstone Lamp / Copper Bulb / Redstone Torch (LIT)
      if (bs.hasProperty(BlockStateProperties.LIT)) {
         boolean lit = bs.getValue(BlockStateProperties.LIT);
         info.state = lit ? "ON" : "OFF";
         info.summary = info.blockName + " · 当前【" + (lit ? "开启/亮起" : "关闭/熄灭") + "】";
         return info;
      }

      // 4. Trapdoor / Door / Fence Gate (OPEN)
      if (bs.hasProperty(BlockStateProperties.OPEN)) {
         boolean open = bs.getValue(BlockStateProperties.OPEN);
         info.state = open ? "ON" : "OFF";
         info.summary = info.blockName + " · 当前【" + (open ? "打开" : "关闭") + "】";
         return info;
      }

      // 5. Comparator mode fallback
      if (bs.hasProperty(BlockStateProperties.MODE_COMPARATOR)) {
         boolean sub = bs.getValue(BlockStateProperties.MODE_COMPARATOR) == ComparatorMode.SUBTRACT;
         info.state = sub ? "ON" : "OFF";
         info.summary = info.blockName + " · 当前【" + (sub ? "减法亮灯" : "比较模式") + "】";
         return info;
      }

      // 6. Redstone Wire / Daylight Detector / Weighted Plate (POWER > 0)
      if (bs.hasProperty(BlockStateProperties.POWER)) {
         int power = bs.getValue(BlockStateProperties.POWER);
         boolean on = power > 0;
         info.state = on ? "ON" : "OFF";
         info.summary = info.blockName + " · 信号 " + power + " 【" + (on ? "有信号" : "无信号") + "】";
         return info;
      }

      info.state = "UNSUPPORTED";
      info.summary = info.blockName + " 非可检测红石状态元件";
      return info;
   }

   /**
    * Pure helper for evaluating expected-state match logic (also directly unit-testable without a server).
    */
   public static boolean shouldSkipForState(String currentState, String expectedState) {
      if (currentState == null) {
         return false;
      }
      boolean wantOn = !"off".equalsIgnoreCase(expectedState != null ? expectedState.trim() : "on");
      if (wantOn && "ON".equalsIgnoreCase(currentState)) {
         return true;
      }
      return !wantOn && "OFF".equalsIgnoreCase(currentState);
   }

   private static String friendlyBlockName(String blockId, Block block) {
      if (blockId == null) {
         return "方块";
      }
      return switch (blockId) {
         case "minecraft:lever" -> "拉杆";
         case "minecraft:note_block" -> "音符盒";
         case "minecraft:redstone_lamp" -> "红石灯";
         case "minecraft:redstone_wire" -> "红石粉";
         case "minecraft:repeater" -> "红石中继器";
         case "minecraft:comparator" -> "红石比较器";
         case "minecraft:redstone_torch", "minecraft:redstone_wall_torch" -> "红石火把";
         case "minecraft:observer" -> "侦测器";
         default -> {
            if (blockId.contains("copper_bulb")) {
               yield "铜灯";
            }
            if (blockId.contains("trapdoor")) {
               yield "活板门";
            }
            if (blockId.contains("fence_gate")) {
               yield "栅栏门";
            }
            if (blockId.contains("door")) {
               yield "门";
            }
            if (blockId.contains("button")) {
               yield "按钮";
            }
            if (blockId.contains("pressure_plate")) {
               yield "压力板";
            }
            yield block.getName().getString();
         }
      };
   }
}
