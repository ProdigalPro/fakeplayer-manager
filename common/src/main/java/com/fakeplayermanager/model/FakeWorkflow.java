package com.fakeplayermanager.model;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A complete two-phase (startup + shutdown) low-code fake player machine workflow.
 * Supports custom workflow naming, custom startup/shutdown switch button labels,
 * independent manual execution, and explicitly configured timed/cyclic scheduling.
 */
public class FakeWorkflow {
   public String id = UUID.randomUUID().toString().substring(0, 8);
   public String name = "新建工作流";
   public String note = "";

   /**
    * Customizable labels for the two switch buttons on the workflow overview card.
    */
   public String startupButtonLabel = "开机";
   public String shutdownButtonLabel = "关机";

   /**
    * Safety option: clear fake player's retained Carpet/Org/Profile actions before spawning & running next steps.
    */
   public boolean clearActionsOnSummon = true;

   /**
    * Optional legacy master toggle kept true by default so standalone redstone_check steps always work seamlessly.
    */
   public boolean redstoneCheckEnabled = true;

   public List<String> requiredFakeIds = new ArrayList<>();
   public List<WorkflowStep> startupSteps = new ArrayList<>();
   public List<WorkflowStep> shutdownSteps = new ArrayList<>();

   // Explicit schedule / timer configuration (must be configured before "定时运行" is enabled)
   public boolean scheduleConfigured = false;
   public boolean delayedStartEnabled = false;
   public int delayedStartSeconds = 10;
   public boolean autoShutdownEnabled = false;
   public int runDurationSeconds = 300;
   public boolean repeatCycleEnabled = false;
   public int cooldownSeconds = 60;

   public String owner = "";
   public long updatedAt = 0L;

   public FakeWorkflow() {
   }

   public String getStartupButtonLabel() {
      return (this.startupButtonLabel != null && !this.startupButtonLabel.isBlank())
         ? this.startupButtonLabel.trim()
         : "开机";
   }

   public String getShutdownButtonLabel() {
      return (this.shutdownButtonLabel != null && !this.shutdownButtonLabel.isBlank())
         ? this.shutdownButtonLabel.trim()
         : "关机";
   }

   /**
    * True only when the user has explicitly saved a valid schedule configuration with at least one positive timer active.
    */
   public boolean isScheduleReady() {
      if (!this.scheduleConfigured) {
         return false;
      }
      return (this.delayedStartEnabled && this.delayedStartSeconds > 0)
         || (this.autoShutdownEnabled && this.runDurationSeconds > 0)
         || (this.repeatCycleEnabled && this.cooldownSeconds > 0);
   }

   public String formatScheduleSummary() {
      if (!this.isScheduleReady()) {
         return "未配置定时";
      }
      List<String> parts = new ArrayList<>();
      if (this.delayedStartEnabled && this.delayedStartSeconds > 0) {
         parts.add("延时" + formatDurationSeconds(this.delayedStartSeconds));
      }
      if (this.autoShutdownEnabled && this.runDurationSeconds > 0) {
         parts.add("运行" + formatDurationSeconds(this.runDurationSeconds) + "后" + this.getShutdownButtonLabel());
      }
      if (this.repeatCycleEnabled && this.cooldownSeconds > 0) {
         parts.add("循环间隔" + formatDurationSeconds(this.cooldownSeconds));
      }
      return parts.isEmpty() ? "未配置定时" : String.join(" · ", parts);
   }

   public List<String> getRequiredFakeIdsResolved() {
      List<String> out = new ArrayList<>();
      if (this.requiredFakeIds != null) {
         for (String id : this.requiredFakeIds) {
            if (id != null && !id.isBlank() && !containsIgnoreCase(out, id.trim())) {
               out.add(id.trim());
            }
         }
      }
      if (out.isEmpty()) {
         collectStepFakeIds(this.startupSteps, out);
         collectStepFakeIds(this.shutdownSteps, out);
      }
      return out;
   }

   public void syncRequiredFakeIdsFromStepsIfEmpty() {
      if (this.requiredFakeIds == null) {
         this.requiredFakeIds = new ArrayList<>();
      }
      if (this.requiredFakeIds.isEmpty()) {
         collectStepFakeIds(this.startupSteps, this.requiredFakeIds);
         collectStepFakeIds(this.shutdownSteps, this.requiredFakeIds);
      }
   }

   public boolean hasRequiredFake(String fakeId) {
      if (fakeId == null || fakeId.isBlank() || this.requiredFakeIds == null) {
         return false;
      }
      return containsIgnoreCase(this.requiredFakeIds, fakeId.trim());
   }

   public void setRequiredFakeIds(List<String> ids) {
      List<String> clean = new ArrayList<>();
      if (ids != null) {
         for (String id : ids) {
            if (id != null && !id.isBlank() && !containsIgnoreCase(clean, id.trim())) {
               clean.add(id.trim());
            }
         }
      }
      this.requiredFakeIds = clean;
   }

   private static void collectStepFakeIds(List<WorkflowStep> steps, List<String> target) {
      if (steps == null) {
         return;
      }
      for (WorkflowStep s : steps) {
         if (s != null && s.targetFakeId != null && !s.targetFakeId.isBlank()) {
            String trimmed = s.targetFakeId.trim();
            if (!containsIgnoreCase(target, trimmed)) {
               target.add(trimmed);
            }
         }
      }
   }

   private static boolean containsIgnoreCase(List<String> list, String value) {
      for (String item : list) {
         if (item != null && item.equalsIgnoreCase(value)) {
            return true;
         }
      }
      return false;
   }

   public FakeWorkflow copy() {
      FakeWorkflow w = new FakeWorkflow();
      w.id = this.id;
      w.name = this.name;
      w.note = this.note;
      w.startupButtonLabel = this.getStartupButtonLabel();
      w.shutdownButtonLabel = this.getShutdownButtonLabel();
      w.clearActionsOnSummon = this.clearActionsOnSummon;
      w.redstoneCheckEnabled = this.redstoneCheckEnabled;
      w.requiredFakeIds = new ArrayList<>();
      if (this.requiredFakeIds != null) {
         for (String fid : this.requiredFakeIds) {
            if (fid != null && !fid.isBlank() && !containsIgnoreCase(w.requiredFakeIds, fid.trim())) {
               w.requiredFakeIds.add(fid.trim());
            }
         }
      }
      w.startupSteps = new ArrayList<>();
      if (this.startupSteps != null) {
         for (WorkflowStep s : this.startupSteps) {
            if (s != null) {
               w.startupSteps.add(s.copy());
            }
         }
      }
      w.shutdownSteps = new ArrayList<>();
      if (this.shutdownSteps != null) {
         for (WorkflowStep s : this.shutdownSteps) {
            if (s != null) {
               w.shutdownSteps.add(s.copy());
            }
         }
      }
      w.scheduleConfigured = this.scheduleConfigured;
      w.delayedStartEnabled = this.delayedStartEnabled;
      w.delayedStartSeconds = Math.max(0, this.delayedStartSeconds);
      w.autoShutdownEnabled = this.autoShutdownEnabled;
      w.runDurationSeconds = Math.max(5, this.runDurationSeconds);
      w.repeatCycleEnabled = this.repeatCycleEnabled;
      w.cooldownSeconds = Math.max(5, this.cooldownSeconds);
      w.owner = this.owner;
      w.updatedAt = this.updatedAt;
      return w;
   }

   public List<WorkflowStep> stepsForPhase(String phase) {
      if ("shutdown".equalsIgnoreCase(phase)) {
         if (this.shutdownSteps == null) {
            this.shutdownSteps = new ArrayList<>();
         }
         return this.shutdownSteps;
      }
      if (this.startupSteps == null) {
         this.startupSteps = new ArrayList<>();
      }
      return this.startupSteps;
   }

   public static String formatDurationSeconds(int totalSec) {
      int sec = Math.max(0, totalSec);
      int h = sec / 3600;
      int m = (sec % 3600) / 60;
      int s = sec % 60;
      if (h > 0) {
         return String.format("%02d:%02d:%02d", h, m, s);
      }
      return String.format("%02d:%02d", m, s);
   }
}
