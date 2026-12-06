# Kittyp Backend (kittyp-be)

Kittyp Backend (`kittyp-be`) is the server-side application powering the Kittyp platform, a modern solution for managing cat litter products, user accounts, orders, and more. Built with Java, Spring Boot, and PostgreSQL, this backend provides robust REST APIs, authentication, and integrations for a seamless e-commerce experience.

---

## Features

- **User Management:** Registration, authentication (JWT), profile management.
- **Product Catalog:** CRUD operations for products, categories, and favorites.
- **Cart & Orders:** Shopping cart, checkout, and order management.
- **Favorites:** User-specific favorite products with pagination and category filtering.
- **Breed catalogue:** `GET /api/v1/public/breeds?species=DOG&search=GSD&pageNumber=1&pageSize=20`
  searches active breed names and aliases case-insensitively. `species` and `search` are optional;
  pages are one-based and page size is capped at 50. Results use the standard `PaginationModel`.
- **Clinic inventory:** `GET /api/v1/clinic/{uuid}/inventory` accepts an optional `search` query parameter for case-insensitive
  partial matches on item name or category. It can be combined with the exact `category` filter and pagination;
  results remain scoped to active items in the selected clinic.
- **Admin Tools:** Role-based access for admin operations.
- **Integrations:** Payment (Razorpay), email (Zoho), AWS S3 for storage.
- **Async & Scheduled Tasks:** Background jobs and scheduled operations.
- **Robust Error Handling:** Centralized exception management.

---

### Parent vaccination records

The authenticated pet owner can list active vaccination records from every clinic via
`GET /api/v1/pet/{uuid}/vaccinations`. Records retain their originating clinic; legacy
records without a clinic are returned with a null clinic. Schedules are not merged or
automatically completed when another clinic records a vaccination.
For growing histories, `GET /api/v1/pet/{uuid}/vaccinations/page` accepts required
`completed` (true or false), one-based `page` (default 1), `size` (default 10, max 50),
and `clinic` (`all`, `__unknown__`, or a clinic UUID). It returns records, page counts,
clinic options, and overlap indicators computed across all clinics and pages. Scheduled
records are ordered by due date and completed records by most recent completion date,
with undated records last.
Only the originating clinic can change or complete its schedules. Schedules with an
unknown origin are read-only until their originating clinic is verified and assigned.

Completed certificates uploaded to the clinical vaccine folder in the configured user
bucket can be opened through the owner-checked
`GET /api/v1/pet/{uuid}/vaccinations/{scheduleId}/certificate` endpoint, which returns a
10-minute signed URL. Other legacy certificate locations are not supported by this
endpoint. Signed links do not make an already-public bucket private; the bucket policy
must separately deny public access to clinical files.

---

### Vaccine schedule reminders

The pet reminder job also processes active, incomplete vaccine schedules due within the
next seven days. It sends an initial reminder on the first run in that window, and a final
reminder one day before the due date (or on the due date if the earlier run was missed).
Each stage is recorded on the vaccine schedule; completed schedules are excluded.
The existing scheduler cron and time zone settings control when the job runs; the due-date
window uses the date in Asia/Kolkata. Clinic-created schedules retain the originating clinic
and use that clinic's active pet enrollment for scheduled email and WhatsApp. Multiple clinics
can create independent schedules for the same vaccine. Push is available for linked users.
For a linked owner, the clinic owner's phone is used if the linked user has no phone number.
Missing enrollment or contact details are logged.

Apply `scripts/add_vaccine_schedule_clinic.sql` before deploying the backend. If the reminder
timestamp columns are missing, also apply `scripts/add_vaccine_reminder_timestamps.sql`.
Existing schedules have a null `clinic_id`. Legacy schedules with multiple active clinic
enrollments are logged and skipped until their originating clinic is verified and assigned;
do not infer the origin from the clinic currently displaying the shared pet chart. Once
assigned, the job reconciles missing messages when the due date is within seven days, or an
authorized clinic user can update the schedule to reschedule them earlier. Check existing
message statuses and sent timestamps before recovery to avoid duplicate sends.

The fields record dispatch attempts, not confirmed delivery: existing
push/email providers may report or handle delivery failures asynchronously, and a retry
after a partial send can produce duplicates.

---

### Breed catalogue deployment

The shared PostgreSQL `breed_master` table stores aliases in a `text[]` column. If Hibernate
schema updates are disabled, apply `scripts/create_breed_master.sql` before starting the
application. Startup creates the case-insensitive species/name index and inserts missing rows
from `src/main/resources/breed-catalog.json`, sourced from the workbook's dog and cat breed
sheets. Existing entries (including inactive entries and edited aliases) are not overwritten.
Startup also adds the aliases column if it is missing. The deployment database user must be
allowed to alter the table, create the index and insert catalogue rows.
The `Breed` entity maps the same column as a non-null list of strings, defaulting to an empty list.

The catalogue is a search aid: pet records continue to store breed as text, so existing and
custom values remain valid. Selecting a result saves its canonical name. Aliases retain the
workbook's explanatory qualifiers; they are search terms, not guarantees of equivalence.

---

## Tech Stack

- **Java 21**
- **Spring Boot 3**
- **PostgreSQL**
- **Maven**
- **Docker**
- **JWT Authentication**
- **Lombok**

---

## Getting Started

### Prerequisites

- Java 21+
- Maven 3.9+
- PostgreSQL database
- Docker (optional, for containerized deployment)

### Environment Variables

The application uses environment variables for configuration. Key variables include:

- `PGUSER`, `PGPASSWORD`, `PGHOST`, `PGPORT`, `PGDATABASE` (PostgreSQL)
- `JWT_SECRET`, `JWT_EXPIRATION`, `JWT_REFRESH_EXPIRATION`
- `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`
- `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY`, `AWS_S3_REGION`, `AWS_S3_INVOICE_BUCKET_NAME`
- `ZOHO_API_KEY`

Set these in your environment or pass them to Docker as needed.

### Running Locally

1. **Clone the repository:**
   ```sh
   git clone https://github.com/your-org/kittyp-be.git
   cd kittyp-be# kittyp-be
