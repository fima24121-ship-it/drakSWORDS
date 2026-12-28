package dev.katanaofdarkness.combat;
public final class CombatState {
    public boolean katanaMode = true, shadowRun, ultimateActive;
    public int shadowTicks, shadowCooldown, dashCooldown, slashCooldown, pistolCooldown, coinCooldown, siphonCooldown, ultimateCooldown, comboStep, comboWindow, coinsInFlight, ultimateCharge, ultimateTicks;
    public void tickCooldowns() {
        if (shadowCooldown > 0) shadowCooldown--; if (dashCooldown > 0) dashCooldown--; if (slashCooldown > 0) slashCooldown--;
        if (pistolCooldown > 0) pistolCooldown--; if (coinCooldown > 0) coinCooldown--; if (siphonCooldown > 0) siphonCooldown--;
        if (ultimateCooldown > 0) ultimateCooldown--; if (comboWindow > 0 && --comboWindow == 0) comboStep = 0;
    }
}
