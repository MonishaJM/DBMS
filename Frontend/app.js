const API_BASE = window.location.origin.startsWith("http")
  ? `${window.location.origin}/api`
  : "http://localhost:8080/api";

// Local fallback state (persisted in localStorage so demo works even when offline)
const defaultState = {
  nextStudentId: 102,
  nextBorrowId: 5001,
  nextReportId: 901,
  students: [
    { studentId: 101, username: "Aarav Sharma", email: "aarav@college.edu", password: "pass123" }
  ],
  librarians: [
    { librarianId: 501, code: "LIB-01", username: "Meera Nair", email: "meera@booknest.org", password: "admin123" }
  ],
  books: [
    { bookId: 1, title: "Effective Java", author: "Joshua Bloch", availableCopies: 3 },
    { bookId: 2, title: "Clean Code", author: "Robert C. Martin", availableCopies: 2 },
    { bookId: 3, title: "Introduction to Algorithms", author: "Thomas H. Cormen", availableCopies: 4 },
    { bookId: 4, title: "Database System Concepts", author: "Abraham Silberschatz", availableCopies: 1 }
  ],
  borrowed: [],
  issues: []
};

let store = JSON.parse(localStorage.getItem("booknest_store")) || defaultState;
let currentUser = null;
let backendOnline = false;

function saveStore() {
  localStorage.setItem("booknest_store", JSON.stringify(store));
}

// Check if Java BookNestServer is running on port 8080
async function checkBackend() {
  const badge = document.getElementById("serverBadge");
  try {
    const controller = new AbortController();
    setTimeout(() => controller.abort(), 1500);
    const res = await fetch(`${API_BASE}/health`, { signal: controller.signal });
    const data = await res.json();
    if (res.ok && data.database) {
      backendOnline = true;
      badge.textContent = "Java API Connected";
      badge.className = "badge badge-online";
    } else {
      backendOnline = false;
      badge.textContent = "Local Demo Mode";
      badge.className = "badge badge-offline";
    }
  } catch {
    backendOnline = false;
    badge.textContent = "Local Demo Mode";
    badge.className = "badge badge-offline";
  }
}

async function syncFromBackend() {
  if (!backendOnline) return;
  try {
    const [booksRes, issuedRes, issuesRes] = await Promise.all([
      fetch(`${API_BASE}/books`),
      fetch(`${API_BASE}/issued`),
      fetch(`${API_BASE}/issues`)
    ]);
    if (booksRes.ok) store.books = await booksRes.json();
    if (issuedRes.ok) store.borrowed = await issuedRes.json();
    if (issuesRes.ok) store.issues = await issuesRes.json();
    saveStore();
  } catch {
    // Keep current store if sync fails
  }
}

function showMessage(elementId, text, type = "success") {
  const el = document.getElementById(elementId);
  el.textContent = text;
  el.className = `alert alert-${type}`;
  el.classList.remove("hidden");
  setTimeout(() => el.classList.add("hidden"), 5000);
}

// Role & Auth Tab Switching
document.querySelectorAll(".role-tab").forEach(btn => {
  btn.addEventListener("click", () => {
    document.querySelectorAll(".role-tab").forEach(b => b.classList.remove("active"));
    btn.classList.add("active");
    const role = btn.dataset.role;
    document.getElementById("studentAuthPanel").classList.toggle("hidden", role !== "student");
    document.getElementById("librarianAuthPanel").classList.toggle("hidden", role !== "librarian");
    document.getElementById("authMessage").classList.add("hidden");
  });
});

document.querySelectorAll(".subtab").forEach(btn => {
  btn.addEventListener("click", () => {
    document.querySelectorAll(".subtab").forEach(b => b.classList.remove("active"));
    btn.classList.add("active");
    const mode = btn.dataset.mode;
    document.getElementById("studentLoginForm").classList.toggle("hidden", mode !== "login");
    document.getElementById("studentRegisterForm").classList.toggle("hidden", mode !== "register");
    document.getElementById("allottedIdBox").classList.add("hidden");
    document.getElementById("authMessage").classList.add("hidden");
  });
});

// 1. STUDENT REGISTRATION (Email + Username + Password -> Auto-Allots Student ID)
document.getElementById("studentRegisterForm").addEventListener("submit", async e => {
  e.preventDefault();
  const email = document.getElementById("regEmail").value.trim();
  const username = document.getElementById("regUsername").value.trim();
  const password = document.getElementById("regPassword").value;

  if (backendOnline) {
    try {
      const res = await fetch(`${API_BASE}/register`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ username, email, password })
      });
      const data = await res.json();
      if (res.ok && data.status === "success") {
        displayAllottedId(data.studentId);
        e.target.reset();
        return;
      } else {
        showMessage("authMessage", data.message || "Registration failed", "error");
        return;
      }
    } catch {
      backendOnline = false;
    }
  }

  // Fallback local registration
  if (store.students.some(s => s.email.toLowerCase() === email.toLowerCase())) {
    showMessage("authMessage", "This Email ID is already registered.", "error");
    return;
  }
  const newId = store.nextStudentId++;
  store.students.push({ studentId: newId, username, email, password });
  saveStore();
  displayAllottedId(newId);
  e.target.reset();
});

function displayAllottedId(studentId) {
  document.getElementById("allottedIdValue").textContent = studentId;
  document.getElementById("allottedIdBox").classList.remove("hidden");
  document.getElementById("loginIdentifier").value = studentId;
}

document.getElementById("copyIdBtn").addEventListener("click", () => {
  const idText = document.getElementById("allottedIdValue").textContent;
  navigator.clipboard.writeText(idText);
  document.getElementById("copyIdBtn").textContent = "Copied!";
  setTimeout(() => (document.getElementById("copyIdBtn").textContent = "Copy ID"), 1500);
});

// 2. STUDENT LOGIN
document.getElementById("studentLoginForm").addEventListener("submit", async e => {
  e.preventDefault();
  const identifier = document.getElementById("loginIdentifier").value.trim();
  const password = document.getElementById("loginPassword").value;

  if (backendOnline) {
    try {
      const res = await fetch(`${API_BASE}/login`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ identifier, password })
      });
      const data = await res.json();
      if (res.ok && data.status === "success") {
        await enterDashboard({
          role: "student",
          studentId: data.studentId,
          username: data.username,
          email: data.email
        });
        return;
      } else {
        showMessage("authMessage", data.message || "Invalid Student credentials", "error");
        return;
      }
    } catch {
      backendOnline = false;
    }
  }

  const found = store.students.find(
    s =>
      (String(s.studentId) === identifier ||
        s.email.toLowerCase() === identifier.toLowerCase() ||
        s.username.toLowerCase() === identifier.toLowerCase()) &&
      s.password === password
  );

  if (found) {
    await enterDashboard({ role: "student", ...found });
  } else {
    showMessage("authMessage", "Invalid Student ID, Username/Email, or Password.", "error");
  }
});

// 3. LIBRARIAN LOGIN
document.getElementById("librarianLoginForm").addEventListener("submit", async e => {
  e.preventDefault();
  const identifier = document.getElementById("libIdentifier").value.trim();
  const password = document.getElementById("libPassword").value;

  if (backendOnline) {
    try {
      const res = await fetch(`${API_BASE}/librarian/login`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ identifier, password })
      });
      const data = await res.json();
      if (res.ok && data.status === "success") {
        await enterDashboard({
          role: "librarian",
          code: data.code,
          username: data.username,
          email: data.email
        });
        return;
      } else {
        showMessage("authMessage", data.message || "Invalid Librarian credentials", "error");
        return;
      }
    } catch {
      backendOnline = false;
    }
  }

  const lib = store.librarians.find(
    l =>
      (l.code.toLowerCase() === identifier.toLowerCase() ||
        l.email.toLowerCase() === identifier.toLowerCase()) &&
      l.password === password
  );

  if (lib) {
    await enterDashboard({ role: "librarian", ...lib });
  } else {
    showMessage("authMessage", "Invalid Librarian Code/Email or Password.", "error");
  }
});

// Enter Role Dashboard
async function enterDashboard(user) {
  currentUser = user;
  await syncFromBackend();

  document.getElementById("authSection").classList.add("hidden");
  document.getElementById("userControls").classList.remove("hidden");

  if (user.role === "student") {
    document.getElementById("userBadge").textContent = `${user.username} (ID: ${user.studentId})`;
    document.getElementById("studentDashboard").classList.remove("hidden");
    document.getElementById("librarianDashboard").classList.add("hidden");
    renderStudentDashboard();
  } else {
    document.getElementById("userBadge").textContent = `Librarian: ${user.username} (${user.code})`;
    document.getElementById("librarianDashboard").classList.remove("hidden");
    document.getElementById("studentDashboard").classList.add("hidden");
    renderLibrarianDashboard();
  }
}

document.getElementById("logoutBtn").addEventListener("click", () => {
  currentUser = null;
  document.getElementById("studentDashboard").classList.add("hidden");
  document.getElementById("librarianDashboard").classList.add("hidden");
  document.getElementById("userControls").classList.add("hidden");
  document.getElementById("authSection").classList.remove("hidden");
});

// STUDENT DASHBOARD RENDERING
function renderStudentDashboard(filter = "") {
  const query = filter.toLowerCase();
  const filteredBooks = store.books.filter(
    b =>
      b.title.toLowerCase().includes(query) ||
      b.author.toLowerCase().includes(query) ||
      String(b.bookId) === query
  );

  const myBorrows = store.borrowed.filter(
    r => Number(r.studentId) === Number(currentUser.studentId) && !r.returned
  );

  document.getElementById("dashStudentId").textContent = currentUser.studentId;
  document.getElementById("dashAvailableCount").textContent = store.books.filter(b => b.availableCopies > 0).length;
  document.getElementById("dashBorrowedCount").textContent = myBorrows.length;

  const grid = document.getElementById("studentBookGrid");
  grid.innerHTML = filteredBooks
    .map(
      book => `
    <div class="book-card">
      <div>
        <span class="book-id-tag">Book ID: ${book.bookId}</span>
        <div class="book-title">${book.title}</div>
        <div class="book-author">by ${book.author}</div>
        <div class="stock-pill ${book.availableCopies > 0 ? "stock-in" : "stock-out"}">
          ${book.availableCopies > 0 ? `${book.availableCopies} copies available` : "Out of stock"}
        </div>
      </div>
      <div class="card-actions">
        <button class="btn btn-primary" ${book.availableCopies <= 0 ? "disabled" : ""} onclick="borrowBook(${book.bookId})">
          Borrow Book
        </button>
        <button class="btn btn-outline" onclick="openIssueModal(${book.bookId}, '${book.title.replace(/'/g, "\\'")}')">
          Report Issue
        </button>
      </div>
    </div>
  `
    )
    .join("");

  const tbody = document.getElementById("borrowedTableBody");
  if (myBorrows.length === 0) {
    tbody.innerHTML = `<tr><td colspan="6" class="muted">You have no borrowed books right now.</td></tr>`;
  } else {
    tbody.innerHTML = myBorrows
      .map(
        r => `
      <tr>
        <td><strong>#${r.borrowId}</strong></td>
        <td>${r.bookId}</td>
        <td>${r.title}</td>
        <td>${r.author}</td>
        <td>${r.borrowDate}</td>
        <td>
          <button class="btn btn-sm btn-accent" onclick="returnBook(${r.borrowId}, ${r.bookId})">Return Book</button>
        </td>
      </tr>
    `
      )
      .join("");
  }
}

document.getElementById("catalogSearch").addEventListener("input", e => {
  renderStudentDashboard(e.target.value);
});

// Borrow Book (Independent of Reporting Issues)
window.borrowBook = async function (bookId) {
  const book = store.books.find(b => b.bookId === bookId);
  if (!book || book.availableCopies <= 0) return;

  if (backendOnline) {
    try {
      const res = await fetch(`${API_BASE}/issue`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ bookId, studentId: currentUser.studentId })
      });
      const data = await res.json();
      if (res.ok && data.status === "success") {
        await syncFromBackend();
        renderStudentDashboard(document.getElementById("catalogSearch").value);
        showMessage("studentToast", `Borrowed "${book.title}"! Borrow Receipt ID: #${data.borrowId}`, "success");
        return;
      } else {
        showMessage("studentToast", data.message || "Could not borrow book.", "error");
        return;
      }
    } catch {
      backendOnline = false;
    }
  }

  book.availableCopies -= 1;
  const borrowId = store.nextBorrowId++;
  store.borrowed.push({
    borrowId,
    bookId: book.bookId,
    studentId: currentUser.studentId,
    title: book.title,
    author: book.author,
    borrowDate: new Date().toISOString().split("T")[0],
    returned: false
  });
  saveStore();
  renderStudentDashboard(document.getElementById("catalogSearch").value);
  showMessage("studentToast", `Borrowed "${book.title}"! Borrow Receipt ID: #${borrowId}`, "success");
};

// Return Borrowed Book
window.returnBook = async function (borrowId, bookId) {
  const record = store.borrowed.find(r => r.borrowId === borrowId && !r.returned);
  if (!record) return;

  if (backendOnline) {
    try {
      const res = await fetch(`${API_BASE}/return`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ borrowId, bookId: bookId || record.bookId })
      });
      const data = await res.json();
      if (res.ok && data.status === "success") {
        await syncFromBackend();
        renderStudentDashboard(document.getElementById("catalogSearch").value);
        showMessage("studentToast", `Returned "${record.title}". Thank you!`, "success");
        return;
      }
    } catch {
      backendOnline = false;
    }
  }

  record.returned = true;
  const book = store.books.find(b => b.bookId === record.bookId);
  if (book) book.availableCopies += 1;

  saveStore();
  renderStudentDashboard(document.getElementById("catalogSearch").value);
  showMessage("studentToast", `Returned "${record.title}". Thank you!`, "success");
};

// Report an Issue Modal (Problems/Damages with a Book)
window.openIssueModal = function (bookId, bookTitle) {
  document.getElementById("issueBookId").value = bookId;
  document.getElementById("issueBookTitle").textContent = `[Book ID: ${bookId}] ${bookTitle}`;
  document.getElementById("issueDescription").value = "";
  document.getElementById("issueModal").classList.remove("hidden");
};

function closeIssueModal() {
  document.getElementById("issueModal").classList.add("hidden");
}

document.getElementById("closeModalBtn").addEventListener("click", closeIssueModal);
document.getElementById("cancelIssueBtn").addEventListener("click", closeIssueModal);

document.getElementById("reportIssueForm").addEventListener("submit", async e => {
  e.preventDefault();
  const bookId = Number(document.getElementById("issueBookId").value);
  const category = document.getElementById("issueCategory").value;
  const details = document.getElementById("issueDescription").value.trim();
  const description = `[${category}] ${details}`;
  const book = store.books.find(b => b.bookId === bookId);

  let reportId = store.nextReportId++;
  if (backendOnline) {
    try {
      const res = await fetch(`${API_BASE}/report-issue`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ bookId, studentId: currentUser.studentId, description })
      });
      if (res.ok) {
        const data = await res.json();
        if (data.reportId) reportId = data.reportId;
        await syncFromBackend();
        closeIssueModal();
        showMessage("studentToast", `Issue reported to Librarian (Ticket #${reportId}).`, "success");
        return;
      }
    } catch {
      // Continue saving locally if backend call fails
    }
  }

  store.issues.unshift({
    reportId,
    bookId,
    bookTitle: book ? book.title : `Book #${bookId}`,
    studentId: currentUser.studentId,
    studentName: currentUser.username,
    description,
    status: "Open"
  });
  saveStore();
  closeIssueModal();
  showMessage("studentToast", `Issue reported to Librarian (Ticket #${reportId}).`, "success");
});

// LIBRARIAN DASHBOARD RENDERING & ACTIONS
function renderLibrarianDashboard() {
  const catBody = document.getElementById("librarianCatalogBody");
  catBody.innerHTML = store.books
    .map(
      b => `
    <tr>
      <td><strong>${b.bookId}</strong></td>
      <td>${b.title}</td>
      <td>${b.author}</td>
      <td>${b.availableCopies}</td>
    </tr>
  `
    )
    .join("");

  const issueBody = document.getElementById("issuesTableBody");
  if (store.issues.length === 0) {
    issueBody.innerHTML = `<tr><td colspan="6" class="muted">No book issues reported by students yet.</td></tr>`;
  } else {
    issueBody.innerHTML = store.issues
      .map(
        i => `
      <tr>
        <td><strong>#${i.reportId}</strong></td>
        <td>[ID ${i.bookId}] ${i.bookTitle}</td>
        <td>${i.studentName} (ID: ${i.studentId})</td>
        <td>${i.description}</td>
        <td><span class="${i.status === "Open" ? "status-open" : "status-resolved"}">${i.status}</span></td>
        <td>
          ${
            i.status === "Open"
              ? `<button class="btn btn-sm btn-primary" onclick="resolveIssue(${i.reportId})">Mark Resolved</button>`
              : `<span class="muted">Resolved</span>`
          }
        </td>
      </tr>
    `
      )
      .join("");
  }
}

// Add Book (Strictly Librarian Only)
document.getElementById("addBookForm").addEventListener("submit", async e => {
  e.preventDefault();
  if (!currentUser || currentUser.role !== "librarian") return;

  const title = document.getElementById("newBookTitle").value.trim();
  const author = document.getElementById("newBookAuthor").value.trim();
  const copies = Number(document.getElementById("newBookCopies").value);

  if (backendOnline) {
    try {
      const res = await fetch(`${API_BASE}/books`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ title, author, copies })
      });
      const data = await res.json();
      if (res.ok && data.status === "success") {
        await syncFromBackend();
        e.target.reset();
        renderLibrarianDashboard();
        showMessage("librarianToast", `Added "${title}" (Book ID: ${data.bookId}) to the catalog.`, "success");
        return;
      }
    } catch {
      backendOnline = false;
    }
  }

  const nextBookId = store.books.length ? Math.max(...store.books.map(b => b.bookId)) + 1 : 1;
  store.books.push({ bookId: nextBookId, title, author, availableCopies: copies });
  saveStore();
  e.target.reset();
  renderLibrarianDashboard();
  showMessage("librarianToast", `Added "${title}" (Book ID: ${nextBookId}) to the catalog.`, "success");
});

window.resolveIssue = async function (reportId) {
  const ticket = store.issues.find(i => i.reportId === reportId);
  if (!ticket) return;

  if (backendOnline) {
    try {
      await fetch(`${API_BASE}/issues/resolve`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ reportId })
      });
    } catch {
      // Fallback locally
    }
  }

  ticket.status = "Resolved";
  saveStore();
  renderLibrarianDashboard();
  showMessage("librarianToast", `Issue Ticket #${reportId} marked as Resolved.`, "success");
};

// Initialize
checkBackend();
