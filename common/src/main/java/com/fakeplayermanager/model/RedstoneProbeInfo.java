package com.fakeplayermanager.model;

/**
 * Snapshot of a live redstone block state check for a workflow step or machine switch.
 */
public class RedstoneProbeInfo {
   public String workflowId = "";
   public String stepId = "";
   public String dimension = "minecraft:overworld";
   public int x = 0;
   public int y = 0;
   public int z = 0;
   public boolean validPos = false;
   public String blockId = "";
   public String blockName = "";
   /**
    * "ON", "OFF", "UNSUPPORTED_NOTE_BLOCK", "UNSUPPORTED", "UNLOADED", "NO_TARGET"
    */
   public String state = "NO_TARGET";
   public String summary = "未检测";

   public RedstoneProbeInfo() {
   }

   public boolean isOn() {
      return "ON".equals(this.state);
   }

   public boolean isOff() {
      return "OFF".equals(this.state);
   }

   public boolean isKnownBooleanState() {
      return isOn() || isOff();
   }

   public boolean isNoteBlock() {
      return "UNSUPPORTED_NOTE_BLOCK".equals(this.state);
   }

   public RedstoneProbeInfo copy() {
      RedstoneProbeInfo c = new RedstoneProbeInfo();
      c.workflowId = this.workflowId;
      c.stepId = this.stepId;
      c.dimension = this.dimension;
      c.x = this.x;
      c.y = this.y;
      c.z = this.z;
      c.validPos = this.validPos;
      c.blockId = this.blockId;
      c.blockName = this.blockName;
      c.state = this.state;
      c.summary = this.summary;
      return c;
   }
}
