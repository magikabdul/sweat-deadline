# Challenges domain

## Concepts

- **Challenge** - a Garmin Connect challenge the owner has joined: name, type (steps, distance,
  active days, activities ...), goal, unit, start and end date.
- **Snapshot** - the progress of every active challenge as read at one synchronisation, stored
  with its timestamp. Daily history comes from snapshots, because Garmin shows only the current
  state.
- **Daily delta** - the difference between the last snapshot of a day and the last snapshot of
  the previous day: what was achieved that day, which challenges were joined, completed or
  newly appeared.
- **Required pace** - what is still needed per remaining day to finish on time:
  `(goal - progress) / days left`, including today.

## Status

Planned. The tables are designed after the Garmin spike shows the real data (roadmap step 2).
