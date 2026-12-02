# Ryan's results demo talk

Draft for issue #19: roughly 60 seconds, spoken over the demo, with no slides.
The spoken script is 131 words. Rehearse it aloud with a timer to check your pace.

## Demo cue

Keep a generated level on screen while speaking. Seed 4 is a useful example:
its [existing screenshot](img/lvl-4.png) shows several chunk types and a cannon
platform climax. Coordinate the on-screen level with Caleb before the talk.

## Spoken script

To evaluate our generator, we tested a hundred seeds against fifteen original
Mario levels and a hundred Notch-generated levels. We ran A-star three times per
map as small Mario, with sixty seconds on the game clock.

Our maps won all three hundred test runs. Notch won ninety-seven percent, and the
originals won about sixty-seven percent. All hundred generated maps were unique
and reproduced exactly, with no retries or fallback repairs.

The tradeoff was variety. Under our tile-distance metric, our maps shared more
structure than Notch's, consistent with reusing a small chunk library.

We also found that the checker rejected valid platform starts in some Notch
maps. We therefore kept checker results separate from agent wins. The takeaway
is that a repeatable generator still needs evaluation of actual play and
structural variety.

## Reference notes, not spoken

- Results: NPCLRF 300/300 wins, original 30/45, Notch 291/300. The three trials
  reuse the same 215 maps; there are 645 gameplay trials, not 645 distinct levels.
- Mean completion: NPCLRF 100%, original 78.62%, Notch 98.95%.
- All 100 generated maps reproduced exactly with zero retries and fallbacks.
- Pairwise tile distance: NPCLRF 0.1022, Notch 0.1678, over 4,950 equal-size
  pairs per dataset. This is a structural descriptor, not a rating of enjoyment.
- The checker missed implicit `%`-platform starts on 71 Notch maps. Keep this
  limitation separate from its conservative jump limits and from agent failures.
- If asked why the agent loses original levels: these are outcomes of one timed
  planning agent under the recorded settings, not proof that the maps are
  impossible for a human. The experiment did not test human fairness or enjoyment.

Full measurements and limitations: [experiment notes](../results/README.md) and
[comparison table](../results/comparison.md).
