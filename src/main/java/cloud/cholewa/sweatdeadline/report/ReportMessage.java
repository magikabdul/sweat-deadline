package cloud.cholewa.sweatdeadline.report;

/** The e-mail as it is sent: a subject and both bodies. */
record ReportMessage(String subject, String text, String html) {
}
