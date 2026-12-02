package forge.neo.match;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Map;
import java.util.StringJoiner;
import java.util.TreeMap;

import forge.ai.ComputerUtil;
import forge.game.card.Card;
import forge.game.combat.Combat;
import forge.game.player.Player;

/**
 * <b>A quien ataca la IA, y con que cuentas.</b> Una linea JSON por cada
 * declaracion de ataque de una IA, en {@code <neo.dataDir>/neo/attacks.jsonl}:
 * la amenaza que Forge le da a cada rival y a quien ataco al final.
 *
 * <p>Las cuentas REPITEN las de {@code AiAttackController.choosePreferredDefenderPlayer}
 * (forge-ai, no se toca): la mesa del rival ({@code evaluateBoardPosition}) mas
 * {@code (20 - vida)^2} si esta por debajo de 20; se quedan los que estan a
 * {@code 10 + turno} puntos del mejor, y de esos sale uno al azar. Monarca e
 * iniciativa (+80) no se repiten aqui.
 *
 * <p>Solo con {@code -Dneo.adviser=true}. Solo lee, y nada de lo que falle aqui
 * puede romper la partida.
 */
final class AttackTrace {

    private static final boolean ON = Boolean.getBoolean("neo.adviser");

    private AttackTrace() {
    }

    /** Antes de declarar: las cuentas, o null si no hay nada que apuntar. */
    static String scores(final Player ai) {
        if (!ON || ai == null || System.getProperty("neo.dataDir") == null) {
            return null;
        }
        try {
            final int turn = ai.getGame().getPhaseHandler().getTurn();
            final StringJoiner out = new StringJoiner(",");
            int max = Integer.MIN_VALUE;
            final Map<String, Integer> totals = new TreeMap<>();
            for (final Player opp : ai.getOpponents()) {
                final int board = ComputerUtil.evaluateBoardPosition(ai, opp);
                final int low = Math.min(20, opp.getStartingLife());
                final int life = opp.getLife();
                final int bonus = life > 0 && life < low ? (low - life) * (low - life) : 0;
                totals.put(opp.getName(), board + bonus);
                max = Math.max(max, board + bonus);
                out.add("{\"name\":\"" + q(opp.getName()) + "\",\"human\":"
                        + (opp.getController() != null && !opp.getController().isAI())
                        + ",\"life\":" + life + ",\"board\":" + board + ",\"lowLife\":" + bonus
                        + ",\"total\":" + (board + bonus) + "}");
            }
            final int limit = max - 10 - turn;
            final StringJoiner cand = new StringJoiner(",");
            totals.forEach((name, total) -> {
                if (total >= limit) {
                    cand.add("\"" + q(name) + "\"");
                }
            });
            return "\"turn\":" + turn + ",\"ai\":\"" + q(ai.getName()) + "\",\"limit\":" + limit
                    + ",\"candidates\":[" + cand + "],\"scores\":[" + out + "]";
        } catch (final RuntimeException e) {
            System.out.println("[adviser] ataque, sin cuentas: " + e);
            return null;
        }
    }

    /** Despues de declarar: a quien ataco, y con cuantas criaturas. */
    static void write(final String scores, final Combat combat) {
        if (scores == null || combat == null) {
            return;
        }
        try {
            final Map<String, Integer> hit = new TreeMap<>();
            for (final Card c : combat.getAttackers()) {
                final Player p = combat.getDefenderPlayerByAttacker(c);
                if (p != null) {
                    hit.merge(p.getName(), 1, Integer::sum);
                }
            }
            final StringJoiner attacked = new StringJoiner(",");
            hit.forEach((name, n) -> attacked.add("\"" + q(name) + "\":" + n));
            synchronized (AttackTrace.class) {
                Files.writeString(Path.of(System.getProperty("neo.dataDir"), "neo", "attacks.jsonl"),
                        "{\"time\":" + System.currentTimeMillis() + "," + scores
                                + ",\"attacked\":{" + attacked + "}}\n",
                        StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            }
        } catch (final RuntimeException | IOException e) {
            System.out.println("[adviser] ataque, no se pudo escribir: " + e);
        }
    }

    private static String q(final String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
