const form = document.querySelector("#note-form");
const search = document.querySelector("#search");
const list = document.querySelector("#notes-list");
const listStatus = document.querySelector("#list-status");
const saveStatus = document.querySelector("#save-status");
const saveButton = document.querySelector("#save-note");
let csrf;
let readNumber = 0;

function setStatus(element, message, isError = false) {
  element.textContent = message;
  element.classList.toggle("error", isError);
}

async function request(path, options) {
  const response = await fetch(path, { cache: "no-store", ...options });
  if (response.status === 401) {
    window.location.assign("/login.html");
    throw new Error("Sign in again to continue.");
  }
  if (response.status === 403) {
    throw new Error("The request was refused. Reload the page to renew your session.");
  }
  if (response.status === 400) {
    throw new Error("Check that the title and note text are filled in and within the length limits.");
  }
  if (!response.ok) {
    throw new Error("Could not complete the request. Reload the page to try again.");
  }
  return response.status === 204 ? null : response.json();
}

function renderNotes(notes, term) {
  list.replaceChildren();
  for (const note of notes) {
    const card = document.createElement("article");
    card.className = "panel note";
    const title = document.createElement("h2");
    const body = document.createElement("p");
    const remove = document.createElement("button");
    title.className = "note-title";
    body.className = "note-body";
    title.textContent = note.title;
    body.textContent = note.body;
    remove.className = "secondary delete";
    remove.type = "button";
    remove.textContent = "Delete";
    remove.setAttribute("aria-label", `Delete note: ${note.title}`);
    remove.disabled = !csrf;
    remove.addEventListener("click", () => deleteNote(note.id, remove));
    card.append(title, body, remove);
    list.append(card);
  }
  const message = term ? `Found ${notes.length} ${notes.length === 1 ? "note" : "notes"}.` : "";
  setStatus(listStatus, notes.length || term ? message : "No notes yet.");
}

async function refreshNotes() {
  const currentRead = ++readNumber;
  const term = search.value.trim();
  try {
    const query = new URLSearchParams({ q: term });
    const notes = await request(`/api/notes?${query}`);
    if (currentRead === readNumber) {
      renderNotes(notes, term);
    }
  } catch (error) {
    if (currentRead === readNumber) {
      setStatus(listStatus, error.message, true);
    }
  }
}

async function deleteNote(id, button) {
  button.disabled = true;
  try {
    await request(`/api/notes/${encodeURIComponent(id)}`, {
      method: "DELETE",
      headers: { [csrf.headerName]: csrf.token }
    });
    await refreshNotes();
  } catch (error) {
    button.disabled = false;
    setStatus(listStatus, error.message, true);
  }
}

form.addEventListener("submit", async (event) => {
  event.preventDefault();
  if (!csrf || saveButton.disabled) {
    return;
  }
  saveButton.disabled = true;
  setStatus(saveStatus, "");
  try {
    await request("/api/notes", {
      method: "POST",
      headers: { "Content-Type": "application/json", [csrf.headerName]: csrf.token },
      body: JSON.stringify(Object.fromEntries(new FormData(form)))
    });
    form.reset();
    search.value = "";
    setStatus(saveStatus, "Note saved.");
    await refreshNotes();
  } catch (error) {
    setStatus(saveStatus, error.message, true);
  } finally {
    saveButton.disabled = false;
  }
});

document.querySelector("#search-form").addEventListener("submit", (event) => {
  event.preventDefault();
  refreshNotes();
});

async function initialize() {
  try {
    csrf = await request("/csrf");
    const logoutToken = document.querySelector("#logout-token");
    logoutToken.name = csrf.parameterName;
    logoutToken.value = csrf.token;
    document.querySelector("#sign-out").disabled = false;
    saveButton.disabled = false;
  } catch (error) {
    setStatus(saveStatus, error.message, true);
  }
  await refreshNotes();
}

initialize();
