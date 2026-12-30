package com.hibi;

import java.time.LocalDate;

/** A short line for the foot of each day page, written for hibi. */
public final class Daily {
    private Daily() { }

    private static final String[][] LINES = {
        {"The first page does not have to be the best one.", "Start where your feet are.", "What would make this year feel roomy?", "Cold mornings reward a slow breakfast.", "Write down one thing you already know how to do well.", "A blank week is an invitation, not a debt.", "Which small habit would you be glad to keep?", "Warm your hands, then begin.", "Notice the light coming back, a minute at a time.", "Enough is a fine goal for today."},
        {"Something under the frost is getting ready.", "Who would be happy to hear from you?", "A short walk still counts.", "Keep one hour unplanned.", "What did you do just because you liked it?", "Soup, socks, and an early night.", "You can change the plan and keep the wish.", "Name one thing that went better than expected.", "The shortest month still has room to rest.", "Look for the first bud."},
        {"Open a window, even for a minute.", "What are you ready to put away with the winter?", "Some things bloom unevenly, and that is fine.", "Fix one little thing that keeps bothering you.", "Rain makes a good excuse to stay in and write.", "Which door have you been meaning to knock on?", "Lighter jacket, lighter list.", "Begin again without announcing it.", "Listen for birds before you check anything else.", "What is growing that you did not plant?"},
        {"Petals do not wait, so go and look.", "Say yes to one thing that sounds fun.", "New routines need patience more than force.", "Draw what you saw, however badly.", "What felt fresh today?", "Take the long way home once.", "A good question can carry a whole week.", "Let the afternoon be a little longer.", "Thank someone for something ordinary.", "Plant something, or water what is there."},
        {"Green everywhere, and no hurry.", "Eat one meal outside.", "What would you do with a spare morning?", "Tidy one drawer and call it spring.", "The best ideas often arrive mid-walk.", "Rest before you are worn out.", "What made you laugh this week?", "Carry water and something to read.", "Try the thing while the weather is kind.", "Record a smell you want to remember."},
        {"The sound of rain is company.", "Halfway through the year: what still matters?", "Dry your umbrella and your worries.", "Hydrangeas change color and nobody minds.", "Do one task at half speed.", "Which promise to yourself deserves another try?", "Long evenings are for loose ends or none at all.", "Write three words for how today felt.", "Cool water, clean sheets, open book.", "Let something be unfinished."},
        {"Shade is a kind of wisdom.", "Make something cold and share it.", "What did summer mean when you were small?", "Early is the best hour in July.", "Wishes are worth writing even when they are silly.", "Slow down where the pavement shimmers.", "Count the cicadas, or do not.", "One good nap improves most plans.", "What would you like to remember from this month?", "Stay up for the stars once."},
        {"Heat makes everyone a little slower.", "Watermelon first, decisions later.", "Call home, wherever that is.", "Which quiet moment did you almost miss?", "Put the phone down where the breeze is.", "Some rest is simply doing less.", "Evening air starts to change. Notice it.", "What have you outgrown, gently?", "Keep the ticket stub.", "A storm clears more than the sky."},
        {"The light turns gold earlier now.", "Sharpen a pencil, start a thing.", "What are you harvesting from spring's effort?", "A clear sky is worth a detour.", "Read a few pages before bed.", "Rearrange one corner and see it anew.", "Who taught you something lately?", "Moon viewing needs no equipment.", "Let the season set your pace.", "Finish one small thing with care."},
        {"Crisp air, clear head.", "Which meal tastes like autumn to you?", "Leaves let go without a meeting about it.", "Take out the warm blanket.", "Look back at a page from spring.", "What is worth doing slowly?", "A borrowed book, a long evening.", "Walk somewhere you have never turned.", "Save a leaf between two pages.", "Be kind to the version of you who made the plan."},
        {"Early dark, warm lamp.", "What would you like to give away?", "Quiet months hold a lot.", "Simmer something and wait.", "Write to someone who will not expect it.", "Which worry turned out smaller?", "Frost on the glass, tea in the cup.", "Gather what you want to keep.", "A list of thanks has no wrong entries.", "Leave a little space before December."},
        {"Count the good days, there were more than you think.", "Light a candle for no reason.", "What carried you through the year?", "Wrap the gift, keep the afternoon.", "The longest night is also a turn.", "Close one loop, then close your eyes.", "Sweep the step and welcome what comes.", "Tell someone what they meant to you this year.", "Soba, a bell, a clean page ahead.", "Well done for getting here."}};

    public static String line(LocalDate d) {
        String[] m = LINES[d.getMonthValue() - 1];
        return m[(d.getDayOfMonth() - 1) % m.length];
    }
}
