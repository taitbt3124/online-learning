package vn.utc.learning;

/** Routing keys of the event contract (design section 5). */
public final class EventTypes {
    private EventTypes() {}
    public static final String EXCHANGE = "learning.events";
    public static final String COURSE_PUBLISHED = "course.published";
    public static final String ENROLLMENT_CREATED = "enrollment.created";
    public static final String ENROLLMENT_CANCELLED = "enrollment.cancelled";
    /** A service could not open access for an enrollment; Enrollment answers with enrollment.cancelled. */
    public static final String ENROLLMENT_FAILED = "enrollment.failed";
    public static final String COURSE_COMPLETED = "course.completed";
    public static final String ASSESSMENT_SUBMITTED = "assessment.submitted";
    public static final String ASSESSMENT_GRADED = "assessment.graded";
}
