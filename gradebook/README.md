# Marks (Android)

A gradebook for a teacher's own phone: classes, students and their marks for each test of the year
(three tests per semester to start with; you can add more). Everything is stored on the phone; no account or internet needed.

![Marks screenshots](../docs/my-marks-screenshots.png)

- **Classes**: four to start with ("Class 1"–"Class 4"). Tap the pencil to type your own name (e.g. 2BAC SH 1). You can also add or delete classes.
- **Press and hold a class** to move it up or down, change its style, rename it or delete it.
- **Class styles**: 8 colours, each with no pattern, a doodle pattern (Doodles, Math, Letters) or a wallpaper (Waves, Mountains, Bokeh, Night sky). They are drawn by the app, so they stay sharp on any screen.
- **Exam drop-down list**: choose the semester and the test. The choice stays the same when you go to another class.
- **Tests**: "Add a test" at the end of each semester in the drop-down list adds Test 4, 5… to that semester. ⋮ → *Tests: add, rename, delete* lets you rename a test (e.g. "Project") or delete it. The tests are the same for every class.
- **Marks**: type a mark out of 20 next to each student (15, 15.5 or 15,5). It is saved straight away. A mark over 20 turns red and isn't saved. Press "Next" on the keyboard to go to the next student.
- **Students from a photo**: in "Add students", choose **Arabic** or **French**, then **Camera** or **Gallery** (several photos at once for lists on more than one page). The app reads the names on the phone, without internet, and puts them in the box so you can correct them before adding. Row numbers, Massar codes, dates and the list's headings are left out.
- **Students by hand**: "Add students" also takes typed names, one per line, so you can add a whole class at once. Tap a name to rename the student, see and edit all their marks, see the semester and year averages, or delete the student.
- **Statistics**: average, highest, lowest and number of students with 10 or more for the chosen exam. Sort by list order, A–Z or best marks.
- **Import**: ⋮ → *Import from Excel or text file* (also on an empty class). Pick an `.xlsx` or `.csv`/`.txt` file: the app shows what it found (students, tests, marks) before anything changes.
  - Works with files exported by this app (Excel, and the CSV of the first version) and ordinary lists: a row of headings with a names column (*Student*, *Nom* + *Prénom*, *النسب* + *الاسم*…) and one column per test (*S1 T1*, *S1 Test 2*, *Semester 2 · Project*, *Devoir 1*, *الفرض 1*…). Tests without a semester go to the semester of the exam you have open. Averages, numbers, codes and dates are left out.
  - A student already in the class (same name) gets the file's marks; their other marks are kept. Tests the app doesn't have yet are added.
  - Old `.xls` files must be saved as `.xlsx` first.
- **Excel**: ⋮ → *Export to Excel*, then *All tests (one file)* or *This test only*, then **Save to phone** or **Share** (WhatsApp, Gmail, Drive…).
  - *All tests*: a first sheet with every test, the semester averages and the year average for each student, plus a class-average row; then one sheet per test.
  - *This test only*: the class list with the marks, the average, highest, lowest and number of students with 10 or more.
  - Averages are Excel formulas, so they update if you change a mark in Excel. Marks under 10 are in red. Classes with Arabic names are laid out right to left.

Averages: a semester average is the average of that semester's tests the student has a mark for; the year average is the average of the two semester averages.

## Lesson progress

Open the side menu (☰ on the main screen, or swipe from the left edge) → **Lesson progress**.

![Lesson progress](../docs/lessons-screenshots.png)

- **Same classes as your marks.** A class named like "1BAC …" follows the 1st Bac plan (yellow book) and "2BAC …" follows the 2nd Bac plan (blue book), with no setup. For any other class, choose a plan from the Lessons screen or from the class's long-press menu (*Year plan*).
- **Each unit lists its lessons**: type (Grammar, Reading…), title and book page.
- **Three statuses per lesson**: *Not started*, *In progress*, *Taught*. Tap a lesson's circle to move it on to the next status.
- **Tap a lesson** to set its status, **the exact day** it was taught (or started) from a calendar, and **the time spent** (− / + by half an hour, or 1 h, 2 h, 3 h, 4 h). Each lesson shows its date and hours; units, classes and the overview add up the hours.
- **Change many at once**: press and hold a lesson (or a whole unit), tap more lessons or units' boxes, then tap **Not started**, **In progress** or **Taught** at the bottom. For *In progress* and *Taught* you pick the day and, if you want, the hours for each lesson. ⋮ → *Select everything before too* picks every lesson since the start of the year, to catch up in one go.
- Each class shows its % taught, current unit and next lesson (▶ to start it, **Taught** when it's done). The Lessons screen compares all your classes.
- ⋮ → *Change year plan* or *Reset progress* (asks first).

## Reading names from photos

Text recognition is [Tesseract](https://github.com/tesseract-ocr/tesseract) (through [Tesseract4Android](https://github.com/adaptech-cz/Tesseract4Android)), with the
`ara` (best) and `fra` (fast) models from `tessdata` in `src/main/assets/tessdata`. Google's ML Kit can't read Arabic.
Before reading, `ImageCleaner` turns the photo into black and white, straightens it and erases the table's lines,
which Tesseract otherwise reads as letters. `NameExtractor` then keeps only the names.

It works on **printed** lists (e.g. from Massar); it can't read handwriting. Tips: hold the phone straight above the page,
in good light, with the whole list in the picture.

## Install

On GitHub, open **Actions**, then the latest **Build APKs** run, download **my-marks-apk**, unzip it and open the `.apk` on your phone (Android 8 or newer).

## Build

```
./gradlew :gradebook:testDebugUnitTest :gradebook:assembleDebug   # APK in gradebook/build/outputs/apk/debug/
```
