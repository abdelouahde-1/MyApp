# My Marks (Android)

A gradebook for a teacher's own phone: classes, students and their marks for the six exams of the year
(Semester 1: Tests 1–3, Semester 2: Tests 1–3). Everything is stored on the phone; no account or internet needed.

![My Marks screenshots](../docs/my-marks-screenshots.png)

- **Classes**: four to start with ("Class 1"–"Class 4"). Tap the pencil to type your own name (e.g. 2BAC SH 1). You can also add or delete classes.
- **Exam drop-down list**: choose Semester 1 or 2, Test 1, 2 or 3. The choice stays the same when you go to another class.
- **Marks**: type a mark out of 20 next to each student (15, 15.5 or 15,5). It is saved straight away. A mark over 20 turns red and isn't saved. Press "Next" on the keyboard to go to the next student.
- **Students**: "Add students" takes one name per line, so you can add a whole class at once. Tap a name to rename the student, see and edit all six marks, see the semester and year averages, or delete the student.
- **Statistics**: average, highest, lowest and number of students with 10 or more for the chosen exam. Sort by list order, A–Z or best marks.
- **Share**: ⋮ → *Share marks (CSV)* sends the class (all exams and averages) by WhatsApp, Gmail, etc. It opens in Excel or Google Sheets.

Averages: a semester average is the average of that semester's tests the student has a mark for; the year average is the average of the two semester averages.

## Install

On GitHub, open **Actions**, then the latest **Build APKs** run, download **my-marks-apk**, unzip it and open the `.apk` on your phone (Android 8 or newer).

## Build

```
./gradlew :gradebook:testDebugUnitTest :gradebook:assembleDebug   # APK in gradebook/build/outputs/apk/debug/
```
