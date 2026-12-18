package com.boox.day.ui.messages

/**
 * Taglines under the DoodleFolio.app logo on the start screen, one per launch (Router: shuffled deck,
 * every one seen once before any repeats).
 *
 * Rewritten 29 Oct 2026: the start screen shows for about 3 s at 22 sp, so each line is at most
 * 50 characters (one line, even on the Go 6's 572 dp) and true to the app:
 * a daily planner (not just a calendar), black and white, no ads, no tracking.
 * Checked by AiFeedbackMessagesTest.
 */
internal val splashTaglines = listOf(
    // DoodleFolio rebrand (Dec 2026): the owner's four lines
    "Think. Write. Do.",
    "Your day, sorted.",
    "From doodles to done.",
    "Less clutter. More clarity."
)
