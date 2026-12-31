// Copyright (c) 2026 Tyler Bignell
// Licensed under the MIT License - see LICENSE file for details

package games.mapquiz;

import platform.Player;

/**
 * A MAP QUIZ player: which team they're on (in a team game), and how many places they've
 * found this game.
 */
public class MapQuizPlayer extends Player {
    private int team = -1;   // the team's number in a team game (-1 = no team yet)
    private int found = 0;   // countries or states this player found this game
    private double land = 0; // their land, in km²

    public MapQuizPlayer(String id, String name) {
        super(id, name);
    }

    void addFound(double area) {
        this.found++;
        this.land += area;
    }

    void resetFound() {
        this.found = 0;
        this.land = 0;
    }

    int getTeam() {return this.team;}
    void setTeam(int team) {this.team = team;}
    int getFound() {return this.found;}
    double getLand() {return this.land;}
}
