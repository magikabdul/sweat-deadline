package cloud.cholewa.sweatdeadline.garmin.model;

import java.math.BigDecimal;

/**
 * Where the owner stands in an ad-hoc challenge's ranking. Nothing about the other players is kept beyond one
 * total: no name, no id.
 *
 * @param rank       the owner's place, 1 being the first
 * @param rivalSteps the third highest total among the <em>other</em> players: what the owner has to reach from below
 *                   the podium, or the best total left below it from on it; {@code null} with fewer than three others
 * @param complete   whether the answer held what the place rests on: the owner's total, and either Garmin's ranking or
 *                   every other total. Only such a place can be a final result
 */
public record GarminStanding(int rank, BigDecimal rivalSteps, boolean complete) {

    /** Places that count (the owner's rule, docs/domain/challenges.md, "Weekly step challenge"). */
    public static final int PODIUM_PLACES = 3;
}
