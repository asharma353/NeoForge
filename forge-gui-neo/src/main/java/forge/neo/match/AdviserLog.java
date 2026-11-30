package forge.neo.match;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;

import forge.game.Game;
import forge.game.card.Card;
import forge.game.card.CardView;
import forge.game.phase.PhaseHandler;
import forge.game.player.Player;
import forge.game.spellability.SpellAbilityStackInstance;
import forge.game.zone.ZoneType;

/**
 * El consejero, paso 1: <b>leer la partida</b>. En cada decision tuya escribe
 * una linea JSON con la mesa y lo que el motor dice que puedes hacer, en
 * {@code <neo.dataDir>/neo/adviser.jsonl}. Todavia no aconseja nada.
 *
 * <p>Solo con {@code -Dneo.adviser=true}. Lo llama
 * {@code SafeActions.Guarded.getActionableCards}, que es donde el motor acaba
 * de calcular lo jugable; aqui solo se LEE, y nada de lo que falle aqui puede
 * romper la partida (se traga la excepcion).
 */
final class AdviserLog {

    private static final boolean ON = Boolean.getBoolean("neo.adviser");
    private static String last = "";

    private AdviserLog() {
    }

    static void write(final Player me, final List<CardView> actionable) {
        final String dir = System.getProperty("neo.dataDir");
        if (!ON || me == null || dir == null) {
            return;
        }
        try {
            final String state = snapshot(me, actionable);
            synchronized (AdviserLog.class) {
                // El motor pregunta varias veces por la misma decision.
                if (state.equals(last)) {
                    return;
                }
                last = state;
                Files.writeString(Path.of(dir, "neo", "adviser.jsonl"),
                        "{\"time\":" + System.currentTimeMillis() + "," + state + "}\n",
                        StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            }
        } catch (final RuntimeException | IOException e) {
            System.out.println("[adviser] no se pudo escribir: " + e);
        }
    }

    static String snapshot(final Player me, final List<CardView> actionable) {
        final Game game = me.getGame();
        final PhaseHandler ph = game.getPhaseHandler();
        final StringBuilder sb = new StringBuilder();
        sb.append("\"turn\":").append(ph.getTurn())
                .append(",\"phase\":").append(q(String.valueOf(ph.getPhase())))
                .append(",\"active\":").append(q(ph.getPlayerTurn() == null ? "" : ph.getPlayerTurn().getName()))
                .append(",\"me\":{\"name\":").append(q(me.getName()))
                .append(",\"life\":").append(me.getLife())
                .append(",\"landsPlayed\":").append(me.getLandsPlayedThisTurn())
                .append(",\"library\":").append(me.getCardsIn(ZoneType.Library).size())
                .append(",\"hand\":").append(cards(me, ZoneType.Hand))
                .append(",\"battlefield\":").append(cards(me, ZoneType.Battlefield))
                .append(",\"graveyard\":").append(cards(me, ZoneType.Graveyard))
                .append(",\"command\":").append(cards(me, ZoneType.Command))
                .append("},\"opponents\":[");
        final StringJoiner opps = new StringJoiner(",");
        for (final Player p : game.getPlayers()) {
            if (p != me) {
                opps.add("{\"name\":" + q(p.getName()) + ",\"life\":" + p.getLife()
                        + ",\"hand\":" + p.getCardsIn(ZoneType.Hand).size()
                        + ",\"library\":" + p.getCardsIn(ZoneType.Library).size()
                        + ",\"graveyard\":" + p.getCardsIn(ZoneType.Graveyard).size()
                        + ",\"battlefield\":" + cards(p, ZoneType.Battlefield)
                        + ",\"command\":" + cards(p, ZoneType.Command) + "}");
            }
        }
        sb.append(opps).append("],\"stack\":[");
        final StringJoiner stack = new StringJoiner(",");
        for (final SpellAbilityStackInstance si : game.getStack()) {
            stack.add(q(si.getStackDescription()));
        }
        sb.append(stack).append("],\"actions\":[");
        // Por id: lo que el motor resalta mas fuerte viene dos veces.
        // ponytail: una accion = una carta, no cada habilidad suya; y con los
        // resaltados apagados en Ajustes la lista llega vacia. Preguntar al motor
        // habilidad por habilidad cuando el paso 3 lo necesite.
        final Map<Integer, String> acts = new LinkedHashMap<>();
        if (actionable != null) {
            for (final CardView cv : actionable) {
                if (cv != null) {
                    acts.put(cv.getId(), "{\"card\":" + q(cv.getName()) + ",\"zone\":"
                            + q(String.valueOf(cv.getZone())) + "}");
                }
            }
        }
        final StringJoiner actions = new StringJoiner(",");
        acts.values().forEach(actions::add);
        actions.add("{\"pass\":true}");
        return sb.append(actions).append("]").toString();
    }

    /** Las cartas de una zona: nombre, fuerza/resistencia si es criatura, y si esta girada. */
    private static String cards(final Player p, final ZoneType zone) {
        final StringJoiner out = new StringJoiner(",", "[", "]");
        for (final Card c : p.getCardsIn(zone).threadSafeIterable()) {
            String s = c.isFaceDown() ? "face-down card" : c.getName();
            if (zone == ZoneType.Battlefield) {
                if (c.isCreature()) {
                    s += " " + c.getNetPower() + "/" + c.getNetToughness();
                }
                if (c.isTapped()) {
                    s += " (tapped)";
                }
            }
            out.add(q(s));
        }
        return out.toString();
    }

    private static String q(final String s) {
        return "\"" + (s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", " ").replace("\r", " ").replace("\t", " ")) + "\"";
    }
}
