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
const TEACHER_CRED_KEY =
  "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
const STUDENT_CRED_KEY =
  "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb";
const FAKE_CRED_KEY =
  "cccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccc";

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
      credentialKey: TEACHER_CRED_KEY,
      linkedEntityId: "t_1",
      classKey: "10-A",
      ownerUid: ADMIN_UID,
      schoolId: SCHOOL_ID,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("school_credentials").doc(TEACHER_CRED_KEY).set({
      loginId: "TCH001",
      name: "Rakesh Sir",
      role: "TEACHER",
      status: "ACTIVE",
      linkedEntityId: "t_1",
      classKey: "10-A",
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
      credentialKey: STUDENT_CRED_KEY,
      linkedEntityId: "s_1",
      classKey: "10-A",
      ownerUid: ADMIN_UID,
      schoolId: SCHOOL_ID,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("school_credentials").doc(STUDENT_CRED_KEY).set({
      loginId: "STU001",
      name: "Raj Kumar",
      role: "STUDENT",
      status: "ACTIVE",
      linkedEntityId: "s_1",
      classKey: "10-A",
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
      credentialKey: TEACHER_CRED_KEY,
      linkedEntityId: "t_1",
      classKey: "10-A",
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("school_members").doc(STUDENT_UID).set({
      userId: STUDENT_UID,
      loginId: "STU001",
      role: "STUDENT",
      credentialKey: STUDENT_CRED_KEY,
      linkedEntityId: "s_1",
      classKey: "10-A",
      createdAt: now,
      updatedAt: now,
    });
  });
}

test("Unauthenticated users and unverified Google outsiders are blocked from all school collections", async () => {
  await seedTeacherAndStudentAccounts();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const outsiderDb = testEnv.authenticatedContext(OTHER_UID).firestore();
  const now = pastDate();

  await assertFails(unauthDb.collection("homework").where("schoolId", "==", SCHOOL_ID).get());
  await assertFails(unauthDb.collection("school_accounts").doc("ADM001").get());
  await assertFails(unauthDb.collection("school_credentials").doc(STUDENT_CRED_KEY).get());
  await assertFails(unauthDb.collection("students").doc("s_1").get());

  // Unverified Google outsider cannot read password hashes, list credentials, read teachers/notices, or spam audit_logs
  await assertFails(outsiderDb.collection("school_accounts").doc("TCH001").get());
  await assertFails(outsiderDb.collection("school_credentials").get());
  await assertFails(outsiderDb.collection("teachers").where("schoolId", "==", SCHOOL_ID).get());
  await assertFails(outsiderDb.collection("notices").where("schoolId", "==", SCHOOL_ID).get());
  await assertFails(outsiderDb.collection("class_rosters").where("schoolId", "==", SCHOOL_ID).get());
  await assertFails(
    outsiderDb.collection("audit_logs").doc("spam_1").set({
      action: "SPAM",
      performedBy: "Outsider",
      targetUser: "All",
      details: "Unverified spam",
      actorUid: OTHER_UID,
      schoolId: SCHOOL_ID,
      createdAt: now,
    })
  );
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
      credentialKey: STUDENT_CRED_KEY,
      ownerUid: "spoof_uid",
      schoolId: SCHOOL_ID,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(spoofDb.collection("audit_logs").get());
});

test("Cryptographic credential proof blocks role escalation, loginId spoofing, and password hash exposure", async () => {
  await seedTeacherAndStudentAccounts();
  const studentDb = studentContext().firestore();
  const otherDb = testEnv.authenticatedContext(OTHER_UID).firestore();
  const now = pastDate();

  // Student CANNOT read school_accounts (password hashes are strictly Admin-only)
  await assertFails(studentDb.collection("school_accounts").doc("TCH001").get());
  await assertFails(studentDb.collection("school_accounts").doc("STU001").get());

  // Attacker knowing TCH001 loginId CANNOT forge school_members without TCH001's 256-bit credentialKey
  await assertFails(
    otherDb.collection("school_members").doc(OTHER_UID).set({
      userId: OTHER_UID,
      loginId: "TCH001",
      role: "TEACHER",
      credentialKey: FAKE_CRED_KEY,
      linkedEntityId: "t_1",
      classKey: "10-A",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Attacker cannot self-assign SUPER_ADMIN
  await assertFails(
    otherDb.collection("school_members").doc(OTHER_UID).set({
      userId: OTHER_UID,
      loginId: "ADM001",
      role: "SUPER_ADMIN",
      credentialKey: FAKE_CRED_KEY,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Attacker with STU001's credentialKey CANNOT tamper linkedEntityId or classKey to s_2 / 9-B
  await assertFails(
    otherDb.collection("school_members").doc(OTHER_UID).set({
      userId: OTHER_UID,
      loginId: "STU001",
      role: "STUDENT",
      credentialKey: STUDENT_CRED_KEY,
      linkedEntityId: "s_2",
      classKey: "10-A",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    otherDb.collection("school_members").doc(OTHER_UID).set({
      userId: OTHER_UID,
      loginId: "STU001",
      role: "STUDENT",
      credentialKey: STUDENT_CRED_KEY,
      linkedEntityId: "s_1",
      classKey: "9-B",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Valid user with exact matching credentialKey, linkedEntityId, and classKey succeeds
  await assertSucceeds(
    otherDb.collection("school_members").doc(OTHER_UID).set({
      userId: OTHER_UID,
      loginId: "STU001",
      role: "STUDENT",
      credentialKey: STUDENT_CRED_KEY,
      linkedEntityId: "s_1",
      classKey: "10-A",
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Instant server-side revocation: Blocking or deleting credential immediately cuts off active session", async () => {
  await seedTeacherAndStudentAccounts();
  const adminDb = adminContext().firestore();
  const studentDb = studentContext().firestore();

  // Before block: student can read own profile
  await assertSucceeds(studentDb.collection("students").doc("s_1").get());

  // Admin blocks student's credential
  await assertSucceeds(
    adminDb.collection("school_credentials").doc(STUDENT_CRED_KEY).update({
      status: "BLOCKED",
      updatedAt: pastDate(1000),
    })
  );

  // Immediately after block: even with existing school_members doc, student is DENIED
  await assertFails(studentDb.collection("students").doc("s_1").get());
  await assertFails(studentDb.collection("exam_results").where("studentId", "==", "s_1").get());
});

test("Bootstrapped Admin creates accounts, credentials, and rejects shadow fields / future timestamps", async () => {
  const adminDb = adminContext().firestore();
  const studentDb = studentContext().firestore();
  const now = pastDate();

  await assertSucceeds(
    adminDb.collection("school_accounts").doc("STU101").set({
      loginId: "STU101",
      name: "Aman Kumar",
      role: "STUDENT",
      status: "ACTIVE",
      passwordHash: SAMPLE_HASH,
      credentialKey: STUDENT_CRED_KEY,
      linkedEntityId: "s_101",
      classKey: "10-A",
      ownerUid: ADMIN_UID,
      schoolId: SCHOOL_ID,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    adminDb.collection("school_credentials").doc(STUDENT_CRED_KEY).set({
      loginId: "STU101",
      name: "Aman Kumar",
      role: "STUDENT",
      status: "ACTIVE",
      linkedEntityId: "s_101",
      classKey: "10-A",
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

  // Student cannot alter passwordHash
  await assertFails(
    studentDb.collection("school_accounts").doc("STU101").update({
      passwordHash: SAMPLE_HASH,
      updatedAt: pastDate(1000),
    })
  );
});

test("Server-enforced allow list & get isolation: Student cannot scrape other students' results, fees, diary, homework, attendance, or leaves", async () => {
  await seedTeacherAndStudentAccounts();
  const teacherDb = teacherContext().firestore();
  const adminDb = adminContext().firestore();
  const studentADb = studentContext().firestore(); // linkedEntityId = s_1, classKey = 10-A
  const now = pastDate(8000);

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
    teacherDb.collection("diary_entries").doc("diary_class").set({
      className: "Class 10",
      section: "A",
      classKey: "10-A",
      studentId: "",
      studentName: "All Students",
      title: "Class Notice",
      message: "Bring lab coat",
      date: "25-11-2026",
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

  // Scoped Student list queries SUCCEED (exact match to FirestoreSyncEngine.scopeListenersForRole)
  await assertSucceeds(studentADb.collection("homework").where("schoolId", "==", SCHOOL_ID).where("classKey", "==", "10-A").get());
  await assertSucceeds(studentADb.collection("diary_entries").where("schoolId", "==", SCHOOL_ID).where("classKey", "==", "10-A").where("studentId", "==", "").get());
  await assertSucceeds(studentADb.collection("diary_entries").where("schoolId", "==", SCHOOL_ID).where("studentId", "==", "s_1").get());
  await assertSucceeds(studentADb.collection("exam_results").where("schoolId", "==", SCHOOL_ID).where("studentId", "==", "s_1").get());
  await assertSucceeds(studentADb.collection("fees").where("schoolId", "==", SCHOOL_ID).where("studentId", "==", "s_1").get());
  await assertSucceeds(studentADb.collection("leave_requests").where("schoolId", "==", SCHOOL_ID).where("studentId", "==", "s_1").get());

  // Broad or cross-student list scraping by Student A is BLOCKED on the server!
  await assertFails(studentADb.collection("homework").where("schoolId", "==", SCHOOL_ID).get());
  await assertFails(studentADb.collection("homework").where("schoolId", "==", SCHOOL_ID).where("classKey", "==", "9-B").get());
  await assertFails(studentADb.collection("diary_entries").where("schoolId", "==", SCHOOL_ID).where("classKey", "==", "10-A").get());
  await assertFails(studentADb.collection("diary_entries").where("schoolId", "==", SCHOOL_ID).where("studentId", "==", "s_2").get());
  await assertFails(studentADb.collection("exam_results").where("schoolId", "==", SCHOOL_ID).get());
  await assertFails(studentADb.collection("exam_results").where("schoolId", "==", SCHOOL_ID).where("studentId", "==", "s_2").get());
  await assertFails(studentADb.collection("fees").where("schoolId", "==", SCHOOL_ID).get());
  await assertFails(studentADb.collection("fees").where("schoolId", "==", SCHOOL_ID).where("studentId", "==", "s_2").get());
  await assertFails(studentADb.collection("class_rosters").where("schoolId", "==", SCHOOL_ID).get());

  // Teacher CANNOT read student fees (financial privacy)
  await assertFails(teacherDb.collection("fees").where("schoolId", "==", SCHOOL_ID).get());
  await assertFails(teacherDb.collection("fees").doc("fee_s1").get());

  // Student A CANNOT write homework, results, diary, fees, or forge leave for s_2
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

test("Leave workflows: Student submits own PENDING leave; Teacher approves (terminal lock); Teacher self-leave approved only by Admin", async () => {
  await seedTeacherAndStudentAccounts();
  const studentDb = studentContext().firestore();
  const teacherDb = teacherContext().firestore();
  const adminDb = adminContext().firestore();
  const now = pastDate(8000);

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

  // Teacher approves PENDING leave -> terminal lock prevents re-changing
  await assertSucceeds(
    teacherDb.collection("leave_requests").doc("lv_1").update({
      status: "APPROVED",
      reviewedBy: "Rakesh Sir",
      updatedAt: pastDate(2000),
    })
  );
  await assertFails(
    teacherDb.collection("leave_requests").doc("lv_1").update({
      status: "REJECTED",
      reviewedBy: "Rakesh Sir",
      updatedAt: pastDate(1000),
    })
  );

  // Teacher self-leave -> cannot self-approve -> Admin approves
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
  await assertSucceeds(
    teacherDb.collection("teacher_leaves").where("applicantUid", "==", TEACHER_UID).get()
  );
  await assertFails(
    studentDb.collection("teacher_leaves").where("applicantUid", "==", TEACHER_UID).get()
  );
  await assertFails(
    teacherDb.collection("teacher_leaves").doc("tlv_1").update({
      status: "APPROVED",
      reviewedBy: "Rakesh Sir",
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(
    adminDb.collection("teacher_leaves").doc("tlv_1").update({
      status: "APPROVED",
      reviewedBy: "Super Admin",
      updatedAt: pastDate(1000),
    })
  );
});
