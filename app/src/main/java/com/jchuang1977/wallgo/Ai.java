package com.jchuang1977.wallgo;

import java.util.List;
import java.util.Random;

final class Ai {
    private final Random random = new Random();

    int placement(Game game) {
        int best = -1;
        double bestValue = -Double.MAX_VALUE;
        for (int at = 0; at < 49; at++) {
            if (game.cells[at] != 0) continue;
            double value = random.nextDouble() * .5;
            for (int i = 0; i < 49; i++) {
                if (game.cells[i] == 2) value += Math.min(4, distance(at, i)) * .6;
                if (game.cells[i] == 1) value -= Math.min(4, distance(at, i)) * .15;
            }
            if (value > bestValue) { bestValue = value; best = at; }
        }
        return best;
    }

    int[] move(Game game) {
        int[] best = null;
        double bestValue = -Double.MAX_VALUE;
        for (int from = 0; from < 49; from++) {
            if (game.cells[from] != 2) continue;
            List<Integer> destinations = game.reachable(from);
            for (int to : destinations) for (int neighbor : Game.neighbors(to)) {
                int edge = Game.wall(to, neighbor);
                if (game.walls[edge]) continue;
                Game candidate = copy(game);
                if (!candidate.move(from, to, edge)) continue;
                double value = evaluate(candidate) + random.nextDouble() * .05;
                if (value > bestValue) { bestValue = value; best = new int[]{from, to, edge}; }
            }
        }
        return best;
    }

    private double evaluate(Game game) {
        if (game.phase == 2) return (game.score[2] - game.score[1]) * 20 + (game.winner == 2 ? 100 : game.winner == 1 ? -100 : 0);
        double value = 0;
        for (int i = 0; i < 49; i++) if (game.cells[i] != 0) {
            int sign = game.cells[i] == 2 ? 1 : -1;
            value += sign * game.reachable(i).size() * .25;
            int open = 0;
            for (int neighbor : Game.neighbors(i)) if (!game.walls[Game.wall(i, neighbor)]) open++;
            value += sign * (4 - open) * .7;
        }
        return value;
    }

    private int distance(int a, int b) { return Math.abs(a / 7 - b / 7) + Math.abs(a % 7 - b % 7); }

    private Game copy(Game game) {
        Game copy = new Game();
        System.arraycopy(game.cells, 0, copy.cells, 0, 49);
        System.arraycopy(game.walls, 0, copy.walls, 0, 84);
        System.arraycopy(game.wallOwners, 0, copy.wallOwners, 0, 84);
        copy.phase = game.phase; copy.turn = game.turn; copy.step = game.step;
        return copy;
    }
}
