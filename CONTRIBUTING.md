# Contributing to larpVIT

## Reporting a problem

Search open and closed issues and pull requests first. If the problem is already reported, add new evidence there. Use the [issue forms](https://github.com/larpvit/larpvit-app/issues/new/choose) for one reproducible problem at a time.

- Tell us which release, device and campus you used, what you did, what you expected and what happened. Intermittent failures are welcome. Describe how often you see them.
- A first-hand report is enough. Screenshots and code are optional. Remove student details and never post logs, backups, OTPs or VTOP pages.
- For findings from reading code, include a minimal reproducer or failing test with synthetic data and the revision you checked. Explain the effect on a user. A list of file locations, lint warnings or speculative improvements alone is insufficient.
- [Report security issues privately](https://github.com/larpvit/larpvit-app/security/advisories/new). Do not test against live accounts or services.
- For a series of findings, send the highest-impact example first and wait for a maintainer response before submitting more. Do not split an audit into a burst of tickets.

## Sending changes

Wait for a maintainer to accept the scope on the issue before opening a PR. Keep one fix per PR. Include a regression test where practical, the commands you ran, their results, and anything you could not test. For UI work, use sample data and describe the before and after. See the [Android setup](android/README.md).

AI assistance is allowed. Disclose substantial use, review every change yourself and say what you verified. You are responsible for the submission. Automated bulk reports, duplicate PRs and unverified generated patches may be closed without review. A maintainer may ask for missing evidence or close a report until it is available. Add new evidence to the original thread.
