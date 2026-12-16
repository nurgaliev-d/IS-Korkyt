const form = document.querySelector("#booking-form");
const fields = document.querySelector("#booking-fields");
const equipmentSelect = document.querySelector("#equipment");
const bookingStatus = document.querySelector("#booking-status");
const scheduleStatus = document.querySelector("#schedule-status");
const scheduleTable = document.querySelector("#schedule-table");
const bookingList = document.querySelector("#booking-list");
const equipmentNames = new Map();
const dateFormat = new Intl.DateTimeFormat(document.documentElement.lang, {
  dateStyle: "medium",
  timeStyle: "short",
  timeZone: "UTC"
});
let scheduleRequest = 0;

async function request(path, options) {
  const response = await fetch(path, { cache: "no-store", ...options });
  if (!response.ok) {
    const error = await response.json().catch(() => ({}));
    throw new Error(error.message || "The request failed. Please try again.");
  }
  return response.status === 204 ? null : response.json();
}

function showStatus(element, message, error = false) {
  element.textContent = message;
  element.classList.toggle("error", error);
}

async function loadEquipment() {
  const items = await request("/api/equipment");
  const list = document.querySelector("#equipment-list");
  for (const item of items) {
    equipmentNames.set(item.id, item.name);
    equipmentSelect.add(new Option(item.name, item.id));

    const card = document.createElement("li");
    const title = document.createElement("h3");
    const description = document.createElement("p");
    title.textContent = item.name;
    description.textContent = item.description;
    card.append(title, description);
    list.append(card);
  }
}

function renderBookings(bookings) {
  bookingList.replaceChildren();
  for (const booking of bookings) {
    const row = bookingList.insertRow();
    row.dataset.bookingId = booking.id;
    const values = [
      equipmentNames.get(booking.equipmentId),
      booking.studentName,
      dateFormat.format(new Date(booking.slot.start + "Z")),
      dateFormat.format(new Date(booking.slot.end + "Z"))
    ];
    for (const value of values) {
      row.insertCell().textContent = value;
    }
    const cancel = document.createElement("button");
    cancel.type = "button";
    cancel.className = "cancel";
    cancel.textContent = "Cancel";
    cancel.setAttribute("aria-label", `Cancel booking for ${booking.studentName}`);
    cancel.addEventListener("click", () => cancelBooking(booking.id, cancel));
    row.insertCell().append(cancel);
  }
  scheduleTable.hidden = bookings.length === 0;
  showStatus(scheduleStatus, bookings.length ? "" : "No bookings yet.");
}

async function refreshSchedule() {
  const requestNumber = ++scheduleRequest;
  try {
    const bookings = await request("/api/bookings");
    if (requestNumber === scheduleRequest) {
      renderBookings(bookings);
    }
  } catch {
    if (requestNumber === scheduleRequest) {
      showStatus(scheduleStatus, "Could not load the current schedule. Refresh the page to try again.", true);
    }
  }
}

async function cancelBooking(id, button) {
  button.disabled = true;
  try {
    await request(`/api/bookings/${id}`, { method: "DELETE" });
    await refreshSchedule();
  } catch (error) {
    showStatus(scheduleStatus, error.message, true);
    button.disabled = false;
  }
}

form.addEventListener("submit", async (event) => {
  event.preventDefault();
  const booking = Object.fromEntries(new FormData(form));
  fields.disabled = true;
  showStatus(bookingStatus, "");
  try {
    await request("/api/bookings", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(booking)
    });
    showStatus(bookingStatus, "Booking confirmed.");
    await refreshSchedule();
  } catch (error) {
    showStatus(bookingStatus, error.message, true);
  } finally {
    fields.disabled = false;
  }
});

async function init() {
  try {
    await loadEquipment();
    await refreshSchedule();
    fields.disabled = false;
  } catch {
    showStatus(bookingStatus, "Could not load equipment. Refresh the page to try again.", true);
    showStatus(scheduleStatus, "Schedule unavailable.", true);
  }
}

init();
