package com.fakeplayermanager.model;

/**
 * Live server-side execution status of a FakeWorkflow, synced to clients for real-time progress & countdown display.
 */
public class WorkflowRuntimeStatus {
   public String workflowId = "";
   /**
    * "IDLE", "DELAYED_START", "STARTING", "RUNNING", "STOPPING", "COOLDOWN"
    */
   public String state = "IDLE";
   /**
    * "", "startup", "shutdown"
    */
   public String activePhase = "";
   public int currentStepIndex = -1;
   public int totalSteps = 0;
   public int stepWaitTicksRemaining = 0;
   public int scheduleTicksRemaining = 0;
   public boolean scheduledMode = false;
   public String statusText = "待机";
   public String lastError = "";

   public WorkflowRuntimeStatus() {
   }

   public boolean isActive() {
      return !"IDLE".equals(this.state);
   }

   public WorkflowRuntimeStatus copy() {
      WorkflowRuntimeStatus s = new WorkflowRuntimeStatus();
      s.workflowId = this.workflowId;
      s.state = this.state;
      s.activePhase = this.activePhase;
      s.currentStepIndex = this.currentStepIndex;
      s.totalSteps = this.totalSteps;
      s.stepWaitTicksRemaining = this.stepWaitTicksRemaining;
      s.scheduleTicksRemaining = this.scheduleTicksRemaining;
      s.scheduledMode = this.scheduledMode;
      s.statusText = this.statusText;
      s.lastError = this.lastError;
      return s;
   }
}
