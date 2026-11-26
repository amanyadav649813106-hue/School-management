const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const SCHOOL_ID = "ideal_public_school_patna";
const ADMIN_UID = "admin_uid_1";
const ADMIN_EMAIL = "amanyadav649813106@gmail.com";
const TEACHER_UID = "teacher_uid_1";
const STUDENT_UID = "student_uid_1";
const OTHER_UID = "other_uid_2";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

const SAMPLE_HASH =
  "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";

function pastDate(offsetMs = 5000) {
  return new Date(Date.now() - offsetMs);
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

function adminContext() {
  return testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  });
}

function unverifiedAdminSpoofContext() {
  return testEnv.authenticatedContext("spoof_uid", {
    email: ADMIN_EMAIL,
    email_verified: false,
  });
}

function teacherContext() {
  return testEnv.authenticatedContext(TEACHER_UID, {
    email: "teacher@example.com",
    email_verified: true,
  });
}

function studentContext() {
  return testEnv.authenticatedContext(STUDENT_UID, {
    email: "student@example.com",
    email_verified: true,
  });
}

async function seedTeacherAndStudentAccounts() {
  const now = pastDate(10000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("school_accounts").doc("TCH001").set({
      loginId: "TCH001",
      name: "Rakesh Sir",
      role: "TEACHER",
      status: "ACTIVE",
      passwordHash: SAMPLE_HASH,
      linkedEntityId: "t_1",
      ownerUid: ADMIN_UID,
      schoolId: SCHOOL_ID,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("school_accounts").doc("STU001").set({
      loginId: "STU001",
      name: "Raj Kumar",
      role: "STUDENT",
      status: "ACTIVE",
      passwordHash: SAMPLE_HASH,
      linkedEntityId: "s_1",
      ownerUid: ADMIN_UID,
      schoolId: SCHOOL_ID,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("students").doc("s_1").set({
      admissionNumber: "IPS-2026-001",
      name: "Raj Kumar",
      rollNumber: "01",
      className: "Class 10",
      section: "A",
      classKey: "10-A",
      fatherName: "Suresh Kumar",
      motherName: "Sunita Devi",
      dob: "01-01-2011",
      gender: "Student",
      mobileNumber: "9876543210",
      address: "Bataganj, Digha, Patna-18",
      admissionDate: "24-11-2026",
      loginId: "STU001",
      status: "ACTIVE",
      ownerUid: ADMIN_UID,
      schoolId: SCHOOL_ID,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("school_members").doc(TEACHER_UID).set({
      userId: TEACHER_UID,
      loginId: "TCH001",
      role: "TEACHER",
      linkedEntityId: "t_1",
      classKey: "10-A",
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("school_members").doc(STUDENT_UID).set({
      userId: STUDENT_UID,
      loginId: "STU001",
      role: "STUDENT",
      linkedEntityId: "s_1",
      classKey: "10-A",
      createdAt: now,
      updatedAt: now,
    });
  });
}

test("Unauthenticated users are blocked from all collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("homework").where("schoolId", "==", SCHOOL_ID).get());
  await assertFails(unauthDb.collection("school_accounts").doc("ADM001").get());
  await assertFails(unauthDb.collection("students").doc("s_1").get());
  await assertFails(unauthDb.collection("diary_entries").where("schoolId", "==", SCHOOL_ID).get());
  await assertFails(unauthDb.collection("teacher_leaves").where("applicantUid", "==", TEACHER_UID).get());
});

test("Email spoofing with email_verified=false is denied Admin privileges", async () => {
  const spoofDb = unverifiedAdminSpoofContext().firestore();
  const now = pastDate();
  await assertFails(
    spoofDb.collection("school_accounts").doc("STU999").set({
      loginId: "STU999",
      name: "Spoof Student",
      role: "STUDENT",
      status: "ACTIVE",
      passwordHash: SAMPLE_HASH,
      ownerUid: "spoof_uid",
      schoolId: SCHOOL_ID,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(spoofDb.collection("audit_logs").get());
});

test("Bootstrapped Admin can create Student, Roster, Teacher, and School Accounts; Student/Teacher cannot", async () => {
  const adminDb = adminContext().firestore();
  const studentDb = studentContext().firestore();
  const now = pastDate();

  // Admin creates school account
  await assertSucceeds(
    adminDb.collection("school_accounts").doc("STU101").set({
      loginId: "STU101",
      name: "Aman Kumar",
      role: "STUDENT",
      status: "ACTIVE",
      passwordHash: SAMPLE_HASH,
      linkedEntityId: "s_101",
      ownerUid: ADMIN_UID,
      schoolId: SCHOOL_ID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Admin creates private student profile + public class roster
  await assertSucceeds(
    adminDb.collection("students").doc("s_101").set({
      admissionNumber: "IPS-2026-101",
      name: "Aman Kumar",
      rollNumber: "01",
      className: "Class 10",
      section: "A",
      classKey: "10-A",
      fatherName: "Manoj Kumar",
      motherName: "Meena Devi",
      mobileNumber: "9999999999",
      address: "Bataganj, Digha, Patna-18",
      loginId: "STU101",
      status: "ACTIVE",
      ownerUid: ADMIN_UID,
      schoolId: SCHOOL_ID,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    adminDb.collection("class_rosters").doc("s_101").set({
      admissionNumber: "IPS-2026-101",
      name: "Aman Kumar",
      rollNumber: "01",
      className: "Class 10",
      section: "A",
      classKey: "10-A",
      loginId: "STU101",
      status: "ACTIVE",
      ownerUid: ADMIN_UID,
      schoolId: SCHOOL_ID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Shadow update / Ghost field rejected
  await assertFails(
    adminDb.collection("school_accounts").doc("STU102").set({
      loginId: "STU102",
      name: "Ghost",
      role: "STUDENT",
      status: "ACTIVE",
      passwordHash: SAMPLE_HASH,
      ownerUid: ADMIN_UID,
      schoolId: SCHOOL_ID,
      ghostField: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Future timestamp rejected
  await assertFails(
    adminDb.collection("school_accounts").doc("STU103").set({
      loginId: "STU103",
      name: "Future",
      role: "STUDENT",
      status: "ACTIVE",
      passwordHash: SAMPLE_HASH,
      ownerUid: ADMIN_UID,
      schoolId: SCHOOL_ID,
      createdAt: new Date(Date.now() + 120000),
      updatedAt: new Date(Date.now() + 120000),
    })
  );

  // Non-admin cannot change password on school_accounts
  await assertFails(
    studentDb.collection("school_accounts").doc("STU101").update({
      passwordHash: SAMPLE_HASH,
      updatedAt: pastDate(1000),
    })
  );

  // Admin can update password hash
  await assertSucceeds(
    adminDb.collection("school_accounts").doc("STU101").update({
      passwordHash: "fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210",
      updatedAt: pastDate(1000),
    })
  );
});

test("PII Isolation: Student can read own profile; non-linked user cannot read student PII", async () => {
  await seedTeacherAndStudentAccounts();
  const studentDb = studentContext().firestore();
  const otherDb = testEnv.authenticatedContext(OTHER_UID).firestore();

  await assertSucceeds(studentDb.collection("students").doc("s_1").get());
  await assertFails(otherDb.collection("students").doc("s_1").get());
  await assertFails(otherDb.collection("students").get());
});

test("Self-assigned SUPER_ADMIN role escalation on school_members is blocked", async () => {
  await seedTeacherAndStudentAccounts();
  const otherDb = testEnv.authenticatedContext(OTHER_UID).firestore();
  const now = pastDate();

  await assertFails(
    otherDb.collection("school_members").doc(OTHER_UID).set({
      userId: OTHER_UID,
      loginId: "ADM001",
      role: "SUPER_ADMIN",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Valid student linking to Admin-created STU001 succeeds
  await assertSucceeds(
    otherDb.collection("school_members").doc(OTHER_UID).set({
      userId: OTHER_UID,
      loginId: "STU001",
      role: "STUDENT",
      linkedEntityId: "s_1",
      classKey: "10-A",
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Teacher sends Homework, Diary, Exam Results -> Student reads them; Student cannot create them", async () => {
  await seedTeacherAndStudentAccounts();
  const teacherDb = teacherContext().firestore();
  const studentDb = studentContext().firestore();
  const now = pastDate();

  // Homework
  await assertSucceeds(
    teacherDb.collection("homework").doc("hw_1").set({
      className: "Class 10",
      section: "A",
      classKey: "10-A",
      subject: "Mathematics",
      title: "Exercise 5.2",
      description: "Solve Q1 to Q10",
      assignedDate: "24-11-2026",
      submissionDate: "26-11-2026",
      teacherName: "Rakesh Sir",
      createdByUid: TEACHER_UID,
      schoolId: SCHOOL_ID,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    studentDb.collection("homework").doc("hw_2").set({
      className: "Class 10",
      section: "A",
      classKey: "10-A",
      subject: "Math",
      title: "Student Hack",
      description: "Nope",
      assignedDate: "24-11-2026",
      submissionDate: "26-11-2026",
      teacherName: "Student",
      createdByUid: STUDENT_UID,
      schoolId: SCHOOL_ID,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    studentDb.collection("homework").where("schoolId", "==", SCHOOL_ID).get()
  );

  // Diary entry
  await assertSucceeds(
    teacherDb.collection("diary_entries").doc("diary_1").set({
      className: "Class 10",
      section: "A",
      classKey: "10-A",
      studentId: "",
      studentName: "All Students",
      title: "Bring Geometry Box",
      message: "Tomorrow practical class in Maths period.",
      date: "24-11-2026",
      teacherName: "Rakesh Sir",
      createdByUid: TEACHER_UID,
      schoolId: SCHOOL_ID,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    studentDb.collection("diary_entries").where("schoolId", "==", SCHOOL_ID).get()
  );

  // Exam result
  await assertSucceeds(
    teacherDb.collection("exam_results").doc("res_1").set({
      studentId: "s_1",
      studentName: "Raj Kumar",
      examName: "Unit Test 1",
      className: "Class 10",
      section: "A",
      classKey: "10-A",
      subject: "Science",
      maxMarks: 100,
      obtainedMarks: 92,
      grade: "A+",
      remarks: "Excellent work",
      teacherName: "Rakesh Sir",
      createdByUid: TEACHER_UID,
      schoolId: SCHOOL_ID,
      createdAt: now,
      updatedAt: now,
    })
  );
  // Invalid marks > maxMarks rejected
  await assertFails(
    teacherDb.collection("exam_results").doc("res_bad").set({
      studentId: "s_1",
      studentName: "Raj Kumar",
      examName: "Unit Test 1",
      className: "Class 10",
      section: "A",
      classKey: "10-A",
      subject: "Science",
      maxMarks: 100,
      obtainedMarks: 120,
      grade: "A+",
      teacherName: "Rakesh Sir",
      createdByUid: TEACHER_UID,
      schoolId: SCHOOL_ID,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    studentDb.collection("exam_results").where("schoolId", "==", SCHOOL_ID).get()
  );
});

test("Leave workflows: Student leave approved by Teacher (terminal lock) & Teacher self-leave approved by Admin", async () => {
  await seedTeacherAndStudentAccounts();
  const studentDb = studentContext().firestore();
  const teacherDb = teacherContext().firestore();
  const adminDb = adminContext().firestore();
  const now = pastDate(8000);

  // Student submits leave
  await assertSucceeds(
    studentDb.collection("leave_requests").doc("lv_1").set({
      studentId: "s_1",
      studentName: "Raj Kumar",
      className: "Class 10",
      section: "A",
      classKey: "10-A",
      fromDate: "25-11-2026",
      toDate: "26-11-2026",
      reason: "Fever",
      status: "PENDING",
      applicantUid: STUDENT_UID,
      schoolId: SCHOOL_ID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Student cannot self-approve
  await assertFails(
    studentDb.collection("leave_requests").doc("lv_1").update({
      status: "APPROVED",
      reviewedBy: "Raj Kumar",
      updatedAt: pastDate(2000),
    })
  );

  // Teacher approves PENDING student leave
  await assertSucceeds(
    teacherDb.collection("leave_requests").doc("lv_1").update({
      status: "APPROVED",
      reviewedBy: "Rakesh Sir",
      updatedAt: pastDate(2000),
    })
  );

  // Terminal State Locking: Teacher cannot re-change APPROVED leave back to REJECTED
  await assertFails(
    teacherDb.collection("leave_requests").doc("lv_1").update({
      status: "REJECTED",
      reviewedBy: "Rakesh Sir",
      updatedAt: pastDate(1000),
    })
  );

  // Teacher submits own self-leave
  await assertSucceeds(
    teacherDb.collection("teacher_leaves").doc("tlv_1").set({
      teacherId: "t_1",
      teacherName: "Rakesh Sir",
      teacherLoginId: "TCH001",
      classTeacherOf: "Class 10-A",
      fromDate: "27-11-2026",
      toDate: "28-11-2026",
      reason: "Family function",
      status: "PENDING",
      applicantUid: TEACHER_UID,
      schoolId: SCHOOL_ID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Teacher can list own leaves; student cannot read teacher leaves
  await assertSucceeds(
    teacherDb.collection("teacher_leaves").where("applicantUid", "==", TEACHER_UID).get()
  );
  await assertFails(
    studentDb.collection("teacher_leaves").where("applicantUid", "==", TEACHER_UID).get()
  );

  // Teacher cannot self-approve own leave
  await assertFails(
    teacherDb.collection("teacher_leaves").doc("tlv_1").update({
      status: "APPROVED",
      reviewedBy: "Rakesh Sir",
      updatedAt: pastDate(1000),
    })
  );

  // Admin approves teacher leave
  await assertSucceeds(
    adminDb.collection("teacher_leaves").doc("tlv_1").update({
      status: "APPROVED",
      reviewedBy: "Super Admin",
      updatedAt: pastDate(1000),
    })
  );
});

test("Strict student isolation & photo attachments: Student A sees only own Result/Diary/Homework/Fees and can only submit own Leave", async () => {
  await seedTeacherAndStudentAccounts();
  const teacherDb = teacherContext().firestore();
  const adminDb = adminContext().firestore();
  const studentADb = studentContext().firestore(); // linkedEntityId = s_1, classKey = 10-A
  const now = pastDate(8000);

  // Teacher uploads Homework (10-A & 9-B), Personal Diary (for s_1 & s_2), Result (for s_1 & s_2) with photos
  await assertSucceeds(
    teacherDb.collection("homework").doc("hw_10a").set({
      className: "Class 10",
      section: "A",
      classKey: "10-A",
      subject: "Physics",
      title: "Ch 1 Notes",
      description: "Read attached worksheet photo",
      assignedDate: "25-11-2026",
      submissionDate: "27-11-2026",
      teacherName: "Rakesh Sir",
      photoBase64: "SAMPLE_BASE64_HW_PHOTO",
      createdByUid: TEACHER_UID,
      schoolId: SCHOOL_ID,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    teacherDb.collection("homework").doc("hw_9b").set({
      className: "Class 9",
      section: "B",
      classKey: "9-B",
      subject: "English",
      title: "Class 9 Only",
      description: "Other class homework",
      assignedDate: "25-11-2026",
      submissionDate: "27-11-2026",
      teacherName: "Rakesh Sir",
      createdByUid: TEACHER_UID,
      schoolId: SCHOOL_ID,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    teacherDb.collection("diary_entries").doc("diary_s1").set({
      className: "Class 10",
      section: "A",
      classKey: "10-A",
      studentId: "s_1",
      studentName: "Raj Kumar",
      title: "Personal Note",
      message: "Good handwriting",
      date: "25-11-2026",
      teacherName: "Rakesh Sir",
      photoBase64: "SAMPLE_BASE64_DIARY_PHOTO",
      createdByUid: TEACHER_UID,
      schoolId: SCHOOL_ID,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    teacherDb.collection("diary_entries").doc("diary_s2").set({
      className: "Class 10",
      section: "A",
      classKey: "10-A",
      studentId: "s_2",
      studentName: "Other Student",
      title: "Private Note for S2",
      message: "Only for S2",
      date: "25-11-2026",
      teacherName: "Rakesh Sir",
      createdByUid: TEACHER_UID,
      schoolId: SCHOOL_ID,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    teacherDb.collection("exam_results").doc("res_s1").set({
      studentId: "s_1",
      studentName: "Raj Kumar",
      examName: "Half Yearly",
      className: "Class 10",
      section: "A",
      classKey: "10-A",
      subject: "Maths",
      maxMarks: 100,
      obtainedMarks: 95,
      grade: "A+",
      remarks: "Topper",
      teacherName: "Rakesh Sir",
      photoBase64: "SAMPLE_BASE64_RESULT_PHOTO",
      createdByUid: TEACHER_UID,
      schoolId: SCHOOL_ID,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    teacherDb.collection("exam_results").doc("res_s2").set({
      studentId: "s_2",
      studentName: "Other Student",
      examName: "Half Yearly",
      className: "Class 10",
      section: "A",
      classKey: "10-A",
      subject: "Maths",
      maxMarks: 100,
      obtainedMarks: 70,
      grade: "B+",
      teacherName: "Rakesh Sir",
      createdByUid: TEACHER_UID,
      schoolId: SCHOOL_ID,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    adminDb.collection("fees").doc("fee_s1").set({
      studentId: "s_1",
      studentName: "Raj Kumar",
      className: "Class 10-A",
      feeType: "Tuition Fee",
      totalAmount: 2500,
      paidAmount: 2500,
      dueDate: "25-11-2026",
      status: "PAID",
      photoBase64: "SAMPLE_BASE64_FEE_RECEIPT",
      createdByUid: ADMIN_UID,
      schoolId: SCHOOL_ID,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    adminDb.collection("fees").doc("fee_s2").set({
      studentId: "s_2",
      studentName: "Other Student",
      className: "Class 10-A",
      feeType: "Tuition Fee",
      totalAmount: 2500,
      paidAmount: 0,
      dueDate: "25-11-2026",
      status: "PENDING",
      createdByUid: ADMIN_UID,
      schoolId: SCHOOL_ID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Student A CAN read own Class 10-A homework, own personal diary, own result, own fee (with photos)
  await assertSucceeds(studentADb.collection("homework").doc("hw_10a").get());
  await assertSucceeds(studentADb.collection("diary_entries").doc("diary_s1").get());
  await assertSucceeds(studentADb.collection("exam_results").doc("res_s1").get());
  await assertSucceeds(studentADb.collection("fees").doc("fee_s1").get());

  // Student A CANNOT read Class 9-B homework or Student S2's personal diary, exam result, or fee!
  await assertFails(studentADb.collection("homework").doc("hw_9b").get());
  await assertFails(studentADb.collection("diary_entries").doc("diary_s2").get());
  await assertFails(studentADb.collection("exam_results").doc("res_s2").get());
  await assertFails(studentADb.collection("fees").doc("fee_s2").get());

  // Student A CANNOT forge a leave request for another student (s_2)
  await assertFails(
    studentADb.collection("leave_requests").doc("lv_forge").set({
      studentId: "s_2",
      studentName: "Other Student",
      className: "Class 10",
      section: "A",
      classKey: "10-A",
      fromDate: "25-11-2026",
      toDate: "26-11-2026",
      reason: "Forged",
      status: "PENDING",
      applicantUid: STUDENT_UID,
      schoolId: SCHOOL_ID,
      createdAt: now,
      updatedAt: now,
    })
  );
});

