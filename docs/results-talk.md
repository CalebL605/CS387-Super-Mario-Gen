# Ryan's results demo talk

Speak while showing a generated level such as [seed 4](img/lvl-4.png).

To evaluate our generator, we tested a hundred generated levels, fifteen
original Mario levels, and a hundred Notch-generated levels. We used the same
A-star agent, running each map three times as small Mario with sixty seconds
on the game clock.

The agent finished all three hundred runs on our levels. It won ninety-seven
percent on Notch and about sixty-seven percent on the originals.

These results show that A-star could reliably finish the generated levels in
our recorded test. The agent uses a timed search, so another run can differ.
A win also does not tell us whether a level is fun for a human player.

Reference: [comparison table](../results/comparison.md).
