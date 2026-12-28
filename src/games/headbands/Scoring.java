// Copyright (c) 2026 Tyler Bignell
// Licensed under the MIT License - see LICENSE file for details

package games.headbands;

import java.util.ArrayList;
import java.util.List;

/**
 * Works out places and points during the guessing.
 */
final class Scoring {
    private Scoring() {
        // only static methods
    }

    /**
     * Works out the current order from who has "Got it!" selected and when they pressed it.
     * First gets (number of players - 1) points, second one less, and so on, so whoever
     * finishes last gets 0. Forfeit (or nothing selected) is 0.
     * These are this round's points only; they're added to scores when the round ends.
     * @param players everyone in the round.
     */
    static void updatePlaces(List<HeadbandsPlayer> players) {
        ArrayList<HeadbandsPlayer> gotIt = new ArrayList<>();
        for (HeadbandsPlayer p : players) {
            p.setPlace(0);
            p.setRoundPoints(0);
            if (p.hasGotIt()) {
                gotIt.add(p);
            }
        }
        gotIt.sort((a, b) -> Long.compare(a.getGotItOrder(), b.getGotItOrder()));
        for (int i = 0; i < gotIt.size(); i++) {
            int place = i + 1;
            gotIt.get(i).setPlace(place);
            gotIt.get(i).setRoundPoints(players.size() - place);
        }
    }
}
