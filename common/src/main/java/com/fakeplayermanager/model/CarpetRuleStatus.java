package com.fakeplayermanager.model;

/**
 * Live server-synchronized descriptor & status for an actually registered Carpet / Carpet-Addition rule.
 * Dynamically discovered from installed SettingsManagers at runtime (no hardcoding missing mods).
 */
public class CarpetRuleStatus {
   public String ruleName = "";
   public boolean modInstalled = true;
   public boolean ruleAvailable = true;
   public boolean enabled = false;
   public String currentValue = "";
   public String commandPrefix = "carpet";
   public String enableValue = "true";
   public String disableValue = "false";
   /**
    * Logical section: "core" | "workflow" | "protect" | "perf"
    */
   public String category = "core";
   public String modShortName = "Carpet";
   public String modDisplayName = "Carpet Mod";
   public String displayName = "";
   public String description = "";
   public String adaptedFeature = "";
   public String categoriesRaw = "";

   public CarpetRuleStatus() {
   }

   public CarpetRuleStatus(
      String ruleName,
      boolean modInstalled,
      boolean ruleAvailable,
      boolean enabled,
      String currentValue,
      String commandPrefix
   ) {
      this.ruleName = ruleName == null ? "" : ruleName;
      this.modInstalled = modInstalled;
      this.ruleAvailable = ruleAvailable;
      this.enabled = enabled;
      this.currentValue = currentValue == null ? "" : currentValue;
      this.commandPrefix = (commandPrefix == null || commandPrefix.isBlank()) ? "carpet" : commandPrefix;
      this.displayName = this.ruleName;
   }

   public String getResolvedDisplayName() {
      return (this.displayName != null && !this.displayName.isBlank()) ? this.displayName : this.ruleName;
   }

   public String getResolvedEnableValue() {
      return (this.enableValue != null && !this.enableValue.isBlank()) ? this.enableValue : "true";
   }

   public String getResolvedDisableValue() {
      return (this.disableValue != null && !this.disableValue.isBlank()) ? this.disableValue : "false";
   }

   public String formatCommand(boolean enable) {
      String pfx = (this.commandPrefix != null && !this.commandPrefix.isBlank()) ? this.commandPrefix : "carpet";
      return "/" + pfx + " " + this.ruleName + " " + (enable ? this.getResolvedEnableValue() : this.getResolvedDisableValue());
   }
}
