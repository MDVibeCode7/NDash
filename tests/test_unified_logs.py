"""Check report entry points and keep the public dashboard independent of the recorder."""
from pathlib import Path
import unittest

src = Path(__file__).resolve().parents[1] / 'ndash/src/main/java/one/ndash'


class UnifiedLogsTest(unittest.TestCase):
    def test_settings_has_one_support_recorder(self):
        activity = (src / 'NDashActivity.java').read_text()
        logs = activity.split('private void showLogSettings(', 1)[1].split('private String pageTitle(', 1)[0]
        self.assertIn('openAdvanced(Page.SETTINGS)', logs)
        self.assertIn('openLogs()', logs)
        self.assertIn('browseTimedRuns()', logs)
        self.assertEqual(activity.count('gearFeedback.startAdvanced('), 1)
        for old in ('gearFeedback.startOctane(', 'gearFeedback.startManualTest(', 'gearFeedback.start('):
            self.assertNotIn(old, activity)
        self.assertIn('openOctaneLearning()', activity)
        self.assertIn('OctanePreview.LivePanel', activity)
        self.assertIn('ADVANCED LOGS V9', activity)
        self.assertIn('AdvancedLog.isV8(gearFeedback.text())', activity)
        self.assertIn('AdvancedLog.isV9(gearFeedback.text())', activity)
        self.assertIn('Review Advanced Logs V8', activity)
        self.assertIn('Review Advanced Logs V9', activity)
        self.assertIn('Advanced Logs V9', (src / 'SignalPanel.java').read_text())
        self.assertEqual(activity.count('DeepInventory.collect('), 1)
        capture = activity.split('private void confirmAdvanced()', 1)[1].split('private void openOctaneLog(', 1)[0]
        self.assertLess(capture.index('I accept · Start'), capture.index('gearFeedback.startAdvanced('))
        self.assertLess(capture.index('gearFeedback.startAdvanced('), capture.index('OCTANE_NAMES.execute('))
        self.assertLess(capture.index('OCTANE_NAMES.execute('), capture.index('DeepInventory.collect('))
        self.assertIn('token.inventory(names, CaptureCandidates.scan(loader), discovery, deep,', capture)

    def test_every_report_has_the_same_review_and_export_boundary(self):
        activity = (src / 'NDashActivity.java').read_text()
        self.assertIn('return page == Page.GEAR_REVIEW;', activity)
        self.assertIn('ManualGearCapture.isReport(report) || AdvancedLog.manualReport(report)', activity)
        report_guard = activity.split('private boolean reportControlsAllowed(', 1)[1].split('private void openGearReview(', 1)[0]
        self.assertIn('requireAdvancedSafety', report_guard)
        self.assertNotIn('gearControlsAllowed()', report_guard)
        self.assertIn('gearUsb.saveReport(', activity)
        self.assertNotIn('gearUsb.save(report,', activity)

    def test_review_uses_display_text_but_exports_the_original(self):
        activity = (src / 'NDashActivity.java').read_text()
        review = activity.split('private void showGearReview(', 1)[1].split('private static String archiveLabel(', 1)[0]
        self.assertIn('style.label(gearPreview.displayPage(gearPreviewPage),', review)
        self.assertIn('String report = gearFeedback.text();', review)
        self.assertIn('saveGearReportToUsb(report)', review)

    def test_late_file_results_do_not_replace_another_dialog(self):
        activity = (src / 'NDashActivity.java').read_text()
        self.assertIn('if (dialog == window) dialog = null;', activity)
        self.assertIn('modalGeneration', activity)
        confirm = activity.split('setPositiveButton("Use selection"', 1)[1].split('prepareReviewedArchives(report, checked);', 1)[0]
        self.assertIn('d != dialog', confirm)
        self.assertIn('dialog = null;', confirm)
        review_exit = activity.split('if (page == Page.GEAR_REVIEW && next != Page.GEAR_REVIEW)', 1)[1]
        self.assertIn('if (dialog != null) dialog.dismiss();', review_exit.split('if (lookShare != null', 1)[0])


if __name__ == '__main__':
    unittest.main()
