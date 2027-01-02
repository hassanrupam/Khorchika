# Khorchika

An Android app for keeping track of money in Bangladesh. It works offline and has no internet permission.

## What it does

- **Accounts:** cash, bank, mobile wallets such as bKash, Nagad and Rocket, DPS and investments. Savings are kept apart from the money you can spend.
- **Income, expenses and transfers:** moving money between your own accounts, such as a DPS deposit, doesn't count as spending.
- **Budgets:** weekly or monthly limits for each category, with suggestions based on what you usually spend.
- **Recurring items:** salary, bills and savings repeat on a schedule. A bill can wait for you to confirm it, with a daily reminder until you do.
- **Insights:** compares each month with your own usual, and estimates where spending is heading.
- **Saving tips:** suggests ways to keep more, and never suggests cutting a need such as rent or medicine.
- **Made for local use:** accepts Bangla digits (০-৯) and groups taka as 12,34,567. Also supports INR, USD, EUR and GBP.
- **Export:** saves your records as a CSV file.

## Built with

Kotlin, Jetpack Compose, Material 3, Room and DataStore. Amounts are stored as whole paisa, so there are no rounding errors from decimals.

## Run it

Open the project in Android Studio and run the `app` configuration on a device or emulator with Android 8.0 or later. Building from the command line needs JDK 17 and the Android SDK:

```sh
./gradlew installDebug
./gradlew testDebugUnitTest
```

The tests in `LogicTest.kt` cover the calculations behind the app.
