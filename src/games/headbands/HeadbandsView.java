// Copyright (c) 2026 Tyler Bignell
// Licensed under the MIT License - see LICENSE file for details

package games.headbands;

import java.util.ArrayList;
import java.util.List;
import platform.Json;
import platform.PlayerStatus;

/**
 * Builds the Headbands parts of what each screen shows: the game's part of the JSON a
 * phone draws its screen from, and what each player is doing on the host's player list.
 * (The platform writes the shared parts: names, scores, who you are, and so on.)
 * Only called while the room is locked, so the game can't change while a view is built.
 */
final class HeadbandsView {
    private HeadbandsView() {
        // only static methods
    }

    /**
     * Adds the game's state to a phone's JSON.
     * Never includes anything a player shouldn't know (like other players' images).
     * @param game the game.
     * @param json the JSON being built.
     * @param me the player asking (null if they haven't joined).
     */
    static void writeState(HeadbandsGame game, StringBuilder json, HeadbandsPlayer me) {
        List<HeadbandsPlayer> players = game.players();
        int state = game.getState();
        json.append(",\"state\":").append(Json.text(game.getStateName()));
        json.append(",\"round\":").append(game.getRound());
        json.append(",\"imageKey\":").append(Json.text(game.getImageKey())); // new every round, for image addresses
        json.append(",\"minPlayers\":").append(HeadbandsGame.minPlayers);
        json.append(",\"endedByHost\":").append(game.isEndedByHost());
        long left = game.countdownLeft();
        if (left >= 0) {
            json.append(",\"endsIn\":").append(left); // "round ends in 3..." in milliseconds
        }
        // -1 if nobody yet (or they left)
        json.append(",\"firstGuesser\":").append(players.indexOf(game.getFirstGuesser()));
        json.append(",\"themed\":").append(game.isThemed());
        json.append(",\"maxRounds\":").append(game.getMaxRounds());
        json.append(",\"turnQuestions\":").append(game.getTurnQuestions()); // 0 in timer mode
        json.append(",\"turnSeconds\":").append(game.getTurnSeconds());     // 0 in questions mode
        json.append(",\"timerLeft\":").append(game.getTimerLeft());         // ms, -1 = not running
        json.append(",\"timerZero\":").append(game.isTimerAtZero());        // just ran out
        json.append(",\"gameOver\":").append(game.isGameOver());
        if (state >= HeadbandsGame.stateUpload) {
            json.append(",\"theme\":").append(Json.text(game.getWinningTheme()));
            json.append(",\"themeFrom\":").append(Json.text(game.getThemeFrom()));
            json.append(",\"themeChanges\":").append(game.getThemeChanges());
            if (state == HeadbandsGame.stateUpload && game.isThemed()) {
                // every suggestion, in the order they were submitted, for the phones' theme
                // wheel (no names: those come at the end of the round)
                List<HeadbandsPlayer> bySubmit = new ArrayList<>();
                for (HeadbandsPlayer p : players) {
                    if (p.getTheme() != null) {
                        bySubmit.add(p);
                    }
                }
                bySubmit.sort((a, b) -> Integer.compare(a.getThemeOrder(), b.getThemeOrder()));
                json.append(",\"themes\":[");
                for (int i = 0; i < bySubmit.size(); i++) {
                    json.append(i > 0 ? "," : "").append(Json.text(bySubmit.get(i).getTheme()));
                }
                json.append(']');
            }
            String targetName = null;
            int target = me == null ? -1 : me.getTarget();
            if (target >= 0 && target < players.size()) { // checked, so a stray link can't crash this
                targetName = players.get(target).getName();
            } else {
                target = -1;
            }
            json.append(",\"targetName\":").append(Json.text(targetName));
            json.append(",\"target\":").append(target);
        }
    }

    /**
     * Adds the game's part of one player's entry in the phones' player list.
     * @param game the game.
     * @param json the JSON being built.
     * @param p the player being described.
     * @param index their place in the list.
     */
    static void writePlayer(HeadbandsGame game, StringBuilder json, HeadbandsPlayer p, int index) {
        json.append(",\"done\":").append(game.isDone(p));
        json.append(",\"place\":").append(p.getPlace());
        json.append(",\"forfeitAt\":").append(p.getForfeitOrder()); // 0 = not forfeited, else when
        json.append(",\"points\":").append(p.getRoundPoints());
        json.append(",\"hasImage\":").append(p.getImage() != null);
        json.append(",\"imageV\":").append(p.getImageVersion()); // changes only when the image does
        if (game.getState() == HeadbandsGame.stateReveal) {
            // who found this player's image: only shown at the reveal
            json.append(",\"foundBy\":").append(Json.text(finderOf(game.players(), index)));
        }
    }

    /**
     * What a player is doing, for the host's list, and their row's colour.
     * Green once they've done their part (theme typed, image uploaded, or "Got it!"),
     * red if they forfeited, gray otherwise.
     * @param game the game.
     * @param p the player.
     * @return e.g. "Finding image - done" in green.
     */
    static PlayerStatus statusOf(HeadbandsGame game, HeadbandsPlayer p) {
        String done = game.isDone(p) ? " - done" : "";
        String doneColour = game.isDone(p) ? PlayerStatus.GREEN : PlayerStatus.GRAY;
        return switch (game.getState()) {
            case HeadbandsGame.stateLobby -> new PlayerStatus("In lobby", PlayerStatus.GRAY);
            case HeadbandsGame.stateTheme -> new PlayerStatus("Theme phase" + done, doneColour);
            case HeadbandsGame.stateUpload -> new PlayerStatus("Finding image" + done, doneColour);
            case HeadbandsGame.stateGuess -> !p.isGuessDone() ? new PlayerStatus("Guessing", PlayerStatus.GRAY)
                    : p.getPlace() > 0 ? new PlayerStatus("Guessing - got it", PlayerStatus.GREEN)
                    : new PlayerStatus("Guessing - forfeited", PlayerStatus.RED);
            case HeadbandsGame.stateReveal -> new PlayerStatus("Viewing results",
                    !p.isGuessDone() ? PlayerStatus.GRAY : p.getPlace() > 0 ? PlayerStatus.GREEN : PlayerStatus.RED);
            default -> new PlayerStatus("Final scores", PlayerStatus.GRAY);
        };
    }

    /**
     * Who was finding an image for a player this round.
     * @param players everyone in the round.
     * @param index the player's place in the list.
     * @return the finder's name, or null if nobody (e.g. the round ended before targets).
     */
    private static String finderOf(List<HeadbandsPlayer> players, int index) {
        for (HeadbandsPlayer p : players) {
            if (p.getTarget() == index) {
                return p.getName();
            }
        }
        return null;
    }
}
