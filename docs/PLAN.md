# Plan

Functions first and rock stable, design last. The steps are issues on GitHub, which hold the details and the current state. Overview: [Start here](https://github.com/denisimmoos/WikAiWalk/issues/1). Open questions: [Decisions needed from Denis](https://github.com/denisimmoos/WikAiWalk/issues/2).

## Why this order

Stage 1 goes straight through the riskiest part: GPS, Wikipedia and voice together, with the screen off. If that is not stable, nothing built on top of it can be. The AI comes second, because the plain article is also its fallback.

## What "rock stable" means

- No crash and no silent stop in 3 real walks in a row of at least 60 minutes each
- Every failure in the table of [the architecture](ARCHITECTURE.md) has been caused on purpose, and the app behaved as described
- The same recorded walk always gives the same announcements
- No open issue labelled `stability`

## Steps

### Stage 1 Hear one spot

The shortest path through the whole app: walk, a real spot is found, and its Wikipedia article is read aloud with the screen off. No AI yet.

1. [Create the Android project and automatic checks](https://github.com/denisimmoos/WikAiWalk/issues/3)
2. [Show my position](https://github.com/denisimmoos/WikAiWalk/issues/4)
3. [Find nearby Wikipedia articles](https://github.com/denisimmoos/WikAiWalk/issues/5)
4. [Rank the interesting spots](https://github.com/denisimmoos/WikAiWalk/issues/6)
5. [Read an article aloud](https://github.com/denisimmoos/WikAiWalk/issues/7)
6. [Run a tour: start, announce, stop](https://github.com/denisimmoos/WikAiWalk/issues/8)
7. [Keep the tour alive with the screen off](https://github.com/denisimmoos/WikAiWalk/issues/9)

### Stage 2 Your own guide

Profiles, AI stories in any language, warnings and follow-up questions.

8. [Store settings and profiles](https://github.com/denisimmoos/WikAiWalk/issues/10)
9. [Keep AI keys safe](https://github.com/denisimmoos/WikAiWalk/issues/11)
10. [Let the AI tell the story](https://github.com/denisimmoos/WikAiWalk/issues/12)
11. [Warn and carry on when the AI fails](https://github.com/denisimmoos/WikAiWalk/issues/13)
12. [Ask follow-up questions](https://github.com/denisimmoos/WikAiWalk/issues/14)

### Stage 3 All functions

Map, images, all settings and everything else shown in the mockup, with plain standard components.

13. [Show the map](https://github.com/denisimmoos/WikAiWalk/issues/15)
14. [Show an image for every spot](https://github.com/denisimmoos/WikAiWalk/issues/16)
15. [Make prompt, formula and data sources adjustable](https://github.com/denisimmoos/WikAiWalk/issues/17)
16. [Finish the tour and cost settings](https://github.com/denisimmoos/WikAiWalk/issues/18)
17. [Add more AI and voice services](https://github.com/denisimmoos/WikAiWalk/issues/19)

### Stage 4 Rock stable

Nothing new. Failure tests, real walks, battery and a version to install.

18. [Test every failure on purpose](https://github.com/denisimmoos/WikAiWalk/issues/20)
19. [Walk real tours](https://github.com/denisimmoos/WikAiWalk/issues/21)
20. [Make a version to install](https://github.com/denisimmoos/WikAiWalk/issues/22)

### Stage 5 Design

Logo, opening screen, friendly guide and the look of the mockup. Starts only after stage 4.

21. [Apply the design](https://github.com/denisimmoos/WikAiWalk/issues/23)

A stage counts as finished when all its steps are closed and Denis has tried the app on a real phone.
