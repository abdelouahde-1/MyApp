# Lessons

An Android app that tracks how far each class has got through the year plan.

![Screens](../docs/lessons-screenshots.png)

- **Navigation drawer**: Overview, then your classes grouped under *1st Bac* and *2nd Bac*
  (starts with 1BAC 1, 1BAC 2, 2BAC 1, 2BAC 2; rename them from a class's ⋮ menu).
- **Year plans built in**, copied from the books' tables of contents:
  1st Bac (the yellow book) and 2nd Bac (the blue book), 10 units each, 77 lessons each.
- **Class screen**: % done, "X of Y lessons", current unit and the next lesson with a **Done** button.
  Every unit shows its progress; open it to see its lessons (type, title, book page).
- **Tap a lesson** to tick or untick it; the day you ticked it is saved and shown.
- **Long-press a lesson** → *Mark all up to here as done* (to catch up quickly).
- **Long-press a unit** (or its ⋮) → mark or unmark the whole unit.
- **⋮ → Reset progress** (asks first).
- Light and dark mode. Everything is saved on the phone (`lessons.json`); no internet needed.

## Build

```
./gradlew :lessons:testDebugUnitTest :lessons:assembleDebug
```

The APK is in `lessons/build/outputs/apk/debug/`. GitHub Actions uploads it as `lessons-apk`.
