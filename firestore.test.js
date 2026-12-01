const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_student_1";
const BOB_UID = "bob_student_2";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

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

test("Unauthenticated user cannot read or write student profile or books", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      studentName: "Aarav",
      studentClass: 7,
      board: "CBSE",
      preferredLanguage: "Hinglish",
      preferredVoice: "Priya",
      speechRate: 0.9,
      totalStudySeconds: 0,
      completedParagraphsCount: 0,
      completedPagesCount: 0,
      completedChaptersCount: 0,
      difficultTopics: [],
      recentQuestions: [],
      revisionTopics: [],
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("books").get()
  );
});

test("Student profile: owner create, partial update, cross-user denial, and shadow field rejection", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      studentName: "Ananya",
      studentClass: 8,
      board: "CBSE",
      preferredLanguage: "Hinglish",
      preferredVoice: "Priya",
      speechRate: 0.9,
      totalStudySeconds: 0,
      completedParagraphsCount: 0,
      completedPagesCount: 0,
      completedChaptersCount: 0,
      difficultTopics: [],
      recentQuestions: [],
      revisionTopics: [],
      createdAt: created,
      updatedAt: created,
    })
  );

  // Partial update of intelligent memory & study position
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      lastBookId: "book_1",
      lastChapterId: "chap_1",
      lastPageIndex: 1,
      lastParagraphIndex: 2,
      lastTeachingStep: "EXPLANATION",
      totalStudySeconds: 180,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cross-user read/write fails
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      studentName: "Hacked",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Shadow field / immutable createdAt / future timestamp fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      studentName: "Future",
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Scanned Book, Chapter, Page, Paragraph & QA History: batch create, read, update, and isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  const bookRef = aliceDb.collection("users").doc(ALICE_UID).collection("books").doc("book_sci_1");
  const chapRef = bookRef.collection("chapters").doc("chap_1");
  const pageRef = bookRef.collection("pages").doc("page_1");
  const paraRef = bookRef.collection("paragraphs").doc("para_1");

  const batch = aliceDb.batch();
  batch.set(bookRef, {
    userId: ALICE_UID,
    title: "NCERT Science Class 7",
    subject: "Science",
    studentClass: 7,
    board: "CBSE",
    totalPages: 1,
    completedPages: 0,
    totalParagraphs: 1,
    completedParagraphs: 0,
    createdAt: created,
    updatedAt: created,
  });
  batch.set(chapRef, {
    userId: ALICE_UID,
    bookId: "book_sci_1",
    chapterNumber: 1,
    title: "Nutrition in Plants",
    completed: false,
    totalParagraphs: 1,
    completedParagraphs: 0,
    createdAt: created,
    updatedAt: created,
  });
  batch.set(pageRef, {
    userId: ALICE_UID,
    bookId: "book_sci_1",
    chapterId: "chap_1",
    pageNumber: 1,
    chapterTitle: "Nutrition in Plants",
    rawText: "Plants prepare their own food by photosynthesis.",
    exercises: ["Define photosynthesis."],
    completed: false,
    createdAt: created,
    updatedAt: created,
  });
  batch.set(paraRef, {
    userId: ALICE_UID,
    bookId: "book_sci_1",
    chapterId: "chap_1",
    pageId: "page_1",
    pageNumber: 1,
    orderIndex: 0,
    blockType: "PARAGRAPH",
    text: "Plants prepare their own food by photosynthesis.",
    difficultWords: ["Photosynthesis - Process of making food using sunlight"],
    bboxTop: 120.5,
    bboxLeft: 80.0,
    bboxBottom: 240.0,
    bboxRight: 910.0,
    completed: false,
    bookmarked: false,
    createdAt: created,
    updatedAt: created,
  });
  await assertSucceeds(batch.commit());

  // List queries succeed for owner (including empty collections)
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("books").get());
  await assertSucceeds(bookRef.collection("paragraphs").orderBy("orderIndex").get());
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("qa_history").get()
  );

  // Update paragraph progress and bookmark
  await assertSucceeds(
    paraRef.update({
      explanationHinglish: "Paudhe apna khana khud banate hain.",
      completed: true,
      bookmarked: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Create QA entry
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("qa_history").doc("qa_1").set({
      userId: ALICE_UID,
      bookId: "book_sci_1",
      chapterId: "chap_1",
      paragraphId: "para_1",
      pageNumber: 1,
      question: "Ma'am photosynthesis kya hota hai?",
      answer: "Yeh wo process hai jisme paudhe sunlight se apna khana banate hain.",
      language: "Hinglish",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject @DocumentId `id` leakage or cross-user access
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("books").doc("book_bad").set({
      id: "book_bad",
      userId: ALICE_UID,
      title: "Bad Book",
      subject: "Math",
      studentClass: 7,
      board: "CBSE",
      totalPages: 0,
      completedPages: 0,
      totalParagraphs: 0,
      completedParagraphs: 0,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("books").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("books").doc("book_sci_1").collection("paragraphs").doc("para_1").get()
  );
});
