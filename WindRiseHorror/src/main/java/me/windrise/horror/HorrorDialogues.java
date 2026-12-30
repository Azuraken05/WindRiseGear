package me.windrise.horror;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public final class HorrorDialogues {
    private HorrorDialogues() {}

    private static final List<String> WHITE_LADY_LINES = List.of(
            "&8[&f??? &8-> &fYou&8] &7&oTulungan mo ako... malamig dito...",
            "&8[&f??? &8-> &fYou&8] &7&oNakita mo ba ang daan pauwi?",
            "&8[&f??? &8-> &fYou&8] &7&oDon't leave me on this road alone...",
            "&8[&f??? &8-> &fYou&8] &7&oWait... I know that face...",
            "&8[&f??? &8-> &fYou&8] &7&oHuwag kang lilingon sa likod mo."
    );

    private static final List<String> KAPRE_LINES = List.of(
            "&8[&cKapre &8-> &fYou&8] &8&oUmalis ka na sa puno ko...",
            "&8[&cKapre &8-> &fYou&8] &8&oI can smell your fear from up here.",
            "&8[&cKapre &8-> &fYou&8] &8&oWhy are you wandering under my branches at midnight?",
            "&8[&cKapre &8-> &fYou&8] &8&oLook up. I'm watching you.",
            "&8[&cKapre &8-> &fYou&8] &8&oGabi na... matulog ka na."
    );

    private static final List<String> TIKTIK_LINES = List.of(
            "&8[&4??? &8-> &fYou&8] &7&o*tik... tik... tik...*",
            "&8[&4??? &8-> &fYou&8] &7&oIf it sounds far away... it's right above you.",
            "&8[&4??? &8-> &fYou&8] &7&oClose your roof. Don't look at the sky.",
            "&8[&4??? &8-> &fYou&8] &7&oI hear your heartbeat through the planks...",
            "&8[&4??? &8-> &fYou&8] &7&o*flapping wings stop suddenly*"
    );

    private static final List<String> SILBON_LINES = List.of(
            "&8[&7Whistler &8-> &fYou&8] &7&oDid you hear that whistle?",
            "&8[&7Whistler &8-> &fYou&8] &7&oWhen it sounds loud, he is far. When it's quiet...",
            "&8[&7Whistler &8-> &fYou&8] &7&oHe counts his bones in the dark. Don't look away.",
            "&8[&7Whistler &8-> &fYou&8] &7&o*a faint whistle stops right behind your ear*"
    );

    private static final List<String> PSST_LINES = List.of(
            "&8[&8??? &8-> &fYou&8] &7&oPsst... behind you.",
            "&8[&8??? &8-> &fYou&8] &7&oPsst. {player}. Turn around.",
            "&8[&8??? &8-> &fYou&8] &7&oDid you hear that knock?",
            "&8[&8??? &8-> &fYou&8] &7&oYou forgot to close your door.",
            "&8[&8??? &8-> &fYou&8] &7&oSomeone is standing just past your torchlight."
    );

    private static final List<String> MIMIC_LINES = List.of(
            "&8[&4{player} &8-> &fYou&8] &c&oThat isn't your reflection.",
            "&8[&4??? &8-> &fYou&8] &c&o&kxx&r &4Don't blink, {player}. &c&kxx",
            "&8[&4??? &8-> &fYou&8] &7&oI know where you built your base, {player}.",
            "&8[&4??? &8-> &fYou&8] &4&oWhy did you let me in?",
            "&8[&4??? &8-> &fYou&8] &c&oStop running. I move when you look away."
    );

    private static final List<List<String>> MONOLOGUES = List.of(
            List.of(
                    "&8[&7??? &8-> &fYou&8] &7&oThe torches won't last all night...",
                    "&8[&7??? &8-> &fYou&8] &7&oCan you hear the humming between the trees?",
                    "&8[&4??? &8-> &fYou&8] &c&oDon't answer if someone calls your name."
            ),
            List.of(
                    "&8[&7??? &8-> &fYou&8] &7&oCount the footsteps around you.",
                    "&8[&7??? &8-> &fYou&8] &7&oWait... why are there two sets?",
                    "&8[&4??? &8-> &fYou&8] &c&oGoodnight, {player}."
            ),
            List.of(
                    "&8[&7??? &8-> &fYou&8] &7&oTabi-tabi po...",
                    "&8[&7??? &8-> &fYou&8] &7&oYou stepped somewhere you shouldn't have.",
                    "&8[&4??? &8-> &fYou&8] &c&oNow it's following you home."
            )
    );

    private static final List<String> SLEEP_LINES = List.of(
            "&8[&7??? &8-> &fYou&8] &7&oDon't close your eyes... something is at the foot of your bed.",
            "&8[&4??? &8-> &fYou&8] &c&oYou can't sleep while I'm watching you.",
            "&8[&7??? &8-> &fYou&8] &7&oSomeone knocked on your window just now..."
    );

    private static final List<String> FAKE_FRIEND_CHAT = List.of(
            "<{friend}> hey {player}, why are you staring at me?",
            "<{friend}> {player} don't turn around",
            "<{friend}> did you just walk past my base?",
            "<{friend}> why are you standing outside in the dark?",
            "<{friend}> wait who is that standing behind you {player}",
            "<{friend}> stop knocking on my door",
            "<{friend}> {player} why isn't your name showing up?",
            "<{friend}> bro turn around..."
    );

    private static final List<String> FAKE_FRIEND_WHISPER = List.of(
            "&7&o{friend} whispers to you: let me in.",
            "&7&o{friend} whispers to you: behind you.",
            "&7&o{friend} whispers to you: why are you alone out here?",
            "&7&o{friend} whispers to you: that's not me next to you.",
            "&7&o{friend} whispers to you: did you hear that humming too?",
            "&7&o{friend} whispers to you: don't look up at the trees.",
            "&7&o{friend} whispers to you: turn around."
    );

    private static final List<String> SOLO_SELF_CHAT = List.of(
            "<{player}> don't turn around",
            "&7&o{player} whispers to you: why are we alone in here?",
            "&7&o{player} whispers to you: someone else is logged in."
    );

    private static final List<String> HALLUCINATION_LINES = List.of(
            "&8&o...did that torch just go out?",
            "&8&o...something is digging behind that wall.",
            "&8&o...you could have sworn someone was standing there."
    );

    public static String whiteLady() { return pick(WHITE_LADY_LINES); }
    public static String kapre() { return pick(KAPRE_LINES); }
    public static String tiktik() { return pick(TIKTIK_LINES); }
    public static String silbon() { return pick(SILBON_LINES); }
    public static String psst(String playerName) { return pick(PSST_LINES).replace("{player}", playerName); }
    public static String mimic(String playerName) { return pick(MIMIC_LINES).replace("{player}", playerName); }
    public static String sleep(String playerName) { return pick(SLEEP_LINES).replace("{player}", playerName); }
    public static String fakeFriendChat(String friendName, String victimName) {
        return pick(FAKE_FRIEND_CHAT).replace("{friend}", friendName).replace("{player}", victimName);
    }
    public static String fakeFriendWhisper(String friendName, String victimName) {
        return pick(FAKE_FRIEND_WHISPER).replace("{friend}", friendName).replace("{player}", victimName);
    }
    public static String soloSelfChat(String victimName) {
        return pick(SOLO_SELF_CHAT).replace("{player}", victimName);
    }
    public static String hallucinationLine() { return pick(HALLUCINATION_LINES); }
    public static List<String> monologue(String playerName) {
        return pick(MONOLOGUES).stream().map(s -> s.replace("{player}", playerName)).toList();
    }

    private static <T> T pick(List<T> list) {
        return list.get(ThreadLocalRandom.current().nextInt(list.size()));
    }
}
