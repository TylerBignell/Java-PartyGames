// Copyright (c) 2026 Tyler Bignell
// Licensed under the MIT License - see LICENSE file for details

package games.headbands;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Decides who finds an image for whom. Each player's target is the index (place in the
 * player list) of the person they're finding an image for.
 * Rules: nobody gets themselves, and everyone gets exactly one image found for them.
 */
final class Targets {
    private Targets() {
        // only static methods
    }

    /**
     * Gives every player a target. Shuffles until nobody is matched with themselves.
     * @param players everyone in the round (2 or more).
     * @param random the random generator to shuffle with.
     */
    static void assign(List<HeadbandsPlayer> players, Random random) {
        ArrayList<Integer> order = new ArrayList<>();
        for (int i = 0; i < players.size(); i++) {
            order.add(i);
        }
        boolean valid;
        do {
            Collections.shuffle(order, random);
            valid = true;
            for (int i = 0; i < order.size(); i++) {
                if (order.get(i) == i) {
                    valid = false;
                }
            }
        } while (!valid);

        for (int i = 0; i < players.size(); i++) {
            players.get(i).setTarget(order.get(i));
        }
    }

    /**
     * Fixes who-finds-for-whom before player k is removed during uploading.
     * The chain "finder -> k -> target" becomes "finder -> target".
     * If that would make someone find their own image (finder and k were swapped),
     * they're slotted into another pair instead.
     * Anyone whose target already has an image counts as uploaded, so nobody redoes work
     * they don't need to.
     * @param players everyone in the round, including k (needs 3 or more).
     * @param k index of the player about to be removed.
     */
    static void beforeRemoving(List<HeadbandsPlayer> players, int k) {
        HeadbandsPlayer gone = players.get(k);
        int t = gone.getTarget();
        HeadbandsPlayer finder = null;
        for (HeadbandsPlayer q : players) {
            if (q.getTarget() == k) {
                finder = q;
            }
        }
        int f = players.indexOf(finder);

        if (f != t) {
            // finder takes over k's target; k may already have found them an image
            finder.setTarget(t);
            finder.setUploaded(gone.isUploaded());
        } else {
            // finder and k were finding for each other. Pick another pair g -> h
            // and make it g -> finder -> h.
            HeadbandsPlayer g = null;
            for (HeadbandsPlayer q : players) {
                if (q != finder && q != gone) {
                    g = q;
                    break;
                }
            }
            int h = g.getTarget();
            boolean gUploaded = g.isUploaded();  // h already has g's image if true
            g.setTarget(f);
            g.setUploaded(gone.isUploaded());    // finder already has k's image if true
            finder.setTarget(h);
            finder.setUploaded(gUploaded);
        }
    }

    /**
     * After player k has been removed: anyone still pointing at them is unlinked (-1), and
     * everyone after them moved up one place in the list, so targets past k move up one too.
     * (With 3+ players during uploading, beforeRemoving already gave the finder a new target.)
     * @param players everyone left.
     * @param k the index the removed player had.
     */
    static void afterRemoving(List<HeadbandsPlayer> players, int k) {
        for (HeadbandsPlayer q : players) {
            if (q.getTarget() == k) {
                q.setTarget(-1); // they were finding an image for the person who left
            } else if (q.getTarget() > k) {
                q.setTarget(q.getTarget() - 1);
            }
        }
    }
}
