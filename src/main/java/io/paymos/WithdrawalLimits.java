package io.paymos;

/** Merchant withdrawal limits returned in {@link WithdrawalOptions}. */
public record WithdrawalLimits(
    String maxAmountUsd, Integer maxActive, Integer freeSlots, boolean whitelistRequired) {}
