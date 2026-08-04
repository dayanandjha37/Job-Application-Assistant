# Job Application Assistant

> An AI-powered job application automation platform built with **Java, Spring Boot, Spring AI, Ollama, Playwright, MySQL, Docker, and LaTeX** that generates job-specific resumes and automates resume updates on Naukri.

## Overview

**Job Application Assistant** is a multi-module Spring Boot application designed to automate two repetitive parts of the job-search process:

1. **Creating customized resumes for individual job descriptions**
2. **Automatically updating the resume on Naukri**

Instead of using the same generic resume for every application, the system analyzes a target **Job Description (JD)**, identifies relevant keywords, compares those keywords against the candidate's actual experience and skills, and generates a customized resume.

A key design goal of the project is to improve keyword alignment **without fabricating experience**. Candidate experience is stored as a **Golden Source of Truth**, and AI-generated experience bullets are grounded against that information before being included in the generated resume.

The customized resume is dynamically converted into LaTeX and compiled into a PDF using a Dockerized TeX Live environment.

A separate automation module uses **Microsoft Playwright** with a persistent Brave browser profile to update the generated resume on Naukri.

---

# Why This Project?

Job seekers commonly face two problems.

### Generic resumes

A single resume may not contain the terminology and keywords used by every job description.

Even when a candidate has relevant experience, differences in wording can reduce how closely the resume aligns with a target role.

### Keeping job portal profiles active

Job portals such as Naukri allow candidates to update their resumes and profiles. Repeatedly performing these updates manually becomes tedious during an active job search.

**Job Application Assistant** addresses both problems by combining:

* Generative AI
* Resume customization
* Keyword analysis
* Structured candidate data
* LaTeX document generation
* Browser automation

into a single system.

---

# Key Features

## AI-Powered Job Description Analysis

The application accepts a job description and uses **Spring AI** with an **Ollama-hosted LLM** to extract relevant keywords.

```text
Job Description
       │
       ▼
   Spring AI
       │
       ▼
 Ollama / LLM
       │
       ▼
Extracted Keywords
```

The extracted keywords can then be analyzed against the candidate's stored information.

---

## Keyword Gap Analysis

The system classifies job-description keywords before allowing them to influence the generated resume.

Conceptually, keywords are separated into categories such as:

```text
Supported Keywords
Known-but-Missing Keywords
Never-Worked Keywords
```

Only effective/supported keywords are passed into the experience rewriting process.

This prevents arbitrary JD keywords from automatically appearing on the candidate's resume.

---

## Golden Source of Truth

One of the core ideas behind the project is the **Golden Source of Truth**.

Instead of allowing the LLM to freely invent work experience, the application stores the candidate's actual experience and accomplishments.

For every previous role, the system provides the AI with:

```text
Target Job Keywords
        +
Golden Source of Truth
        │
        ▼
      LLM
        │
        ▼
Customized Experience Bullets
```

This allows the system to adapt wording toward a target job while keeping the generated content grounded in the candidate's actual experience.

---

## AI-Assisted Experience Rewriting

For every stored work experience, the application sends the relevant JD keywords and Golden Source of Truth to the LLM.

The resulting content is transformed into resume-ready bullet points.

Example conceptual transformation:

```text
Candidate Experience
        +
Relevant JD Keywords
        │
        ▼
Spring AI + Ollama
        │
        ▼
Job-Specific Experience Bullets
```

---

## Dynamic Resume Generation

The application dynamically constructs the resume from structured candidate information.

Currently supported resume sections include:

* Personal Information
* Education
* Work Experience
* Projects
* Technical Skills

The application replaces placeholders inside a LaTeX resume template with the assembled candidate data.

Example:

```text
$name$
$email$
$phone$
$linkedin$
$github$
$location$

$education$
$experience$
$projects$
$skills$
```

The system also escapes LaTeX-sensitive characters before inserting candidate data into the document.

---

## LaTeX-Based Resume Rendering

Instead of generating a resume using HTML or plain text, the project uses **LaTeX** for deterministic resume formatting.

```text
Resume Data
     │
     ▼
LaTeX Template
     │
     ▼
Generated .tex
     │
     ▼
  pdflatex
     │
     ▼
Resume PDF
```

This provides precise control over formatting while keeping the generated resume suitable for professional applications.

---

## Dockerized PDF Generation

LaTeX compilation is isolated inside Docker.

The application:

1. Creates a temporary directory.
2. Writes the generated LaTeX source.
3. Starts a TeX Live Docker container.
4. Executes `pdflatex`.
5. Reads the generated PDF.
6. Deletes temporary compilation files.

Conceptually:

```bash
docker run --rm \
  -v <temporary-directory>:/work \
  -w /work \
  texlive/texlive:latest \
  pdflatex \
  -interaction=nonstopmode \
  -halt-on-error \
  resumeSWE.tex
```

A compilation timeout is also used to prevent hanging LaTeX processes.

---

## Automated Naukri Resume Updates

The second major module automates resume updates on Naukri using **Microsoft Playwright**.

The automation uses a persistent Brave browser profile so that an authenticated browser session can be reused.

```text
Generated Resume
       │
       ▼
Naukri Resume Uploader
       │
       ▼
Playwright
       │
       ▼
Persistent Brave Profile
       │
       ▼
Naukri Profile
       │
       ▼
Update Resume
```

---

## Login Session Handling

If the existing Naukri session has expired, the automation detects the login page.

Instead of attempting to bypass authentication, the application pauses and allows the user to log in manually.

After authentication succeeds, the automation navigates back to the profile page and continues the resume-upload workflow.

---

## CAPTCHA Detection

The automation checks for common CAPTCHA indicators.

If a CAPTCHA appears:

```text
CAPTCHA Detected
       │
       ▼
Audible Alert
       +
Desktop Notification
       │
       ▼
Manual User Resolution
       │
       ▼
Automation Continues
```

The application waits for manual resolution rather than attempting to bypass CAPTCHA protections.

---

## Resume Upload Verification

After uploading the resume, the application attempts to verify whether the update succeeded.

Verification checks include:

* Uploaded filename appearing on the page
* Resume update confirmation
* Successful upload messages
* Resume updated messages

This provides an additional verification step instead of assuming the file upload succeeded.

---

# System Architecture

```text
                         ┌──────────────────────────────┐
                         │      Job Description         │
                         └──────────────┬───────────────┘
                                        │
                                        ▼
                         ┌──────────────────────────────┐
                         │     Keyword Extraction       │
                         │       Spring AI              │
                         └──────────────┬───────────────┘
                                        │
                                        ▼
                         ┌──────────────────────────────┐
                         │   Keyword Gap Analysis       │
                         │                              │
                         │ Supported                    │
                         │ Known-but-Missing            │
                         │ Never-Worked                 │
                         └──────────────┬───────────────┘
                                        │
                              Effective Keywords
                                        │
                                        ▼
┌─────────────────────┐      ┌──────────────────────────────┐
│                     │      │                              │
│      MySQL          ├─────►│ Resume Data Assembler        │
│                     │      │                              │
│ User Details        │      └──────────────┬───────────────┘
│ Education           │                     │
│ Experience          │                     ▼
│ Technical Skills    │      ┌──────────────────────────────┐
│ Projects            │      │ Experience Rewriting         │
│ Golden Source       │      │ Spring AI + Ollama           │
│                     │      └──────────────┬───────────────┘
└─────────────────────┘                     │
                                            ▼
                             ┌──────────────────────────────┐
                             │     ResumeData               │
                             └──────────────┬───────────────┘
                                            │
                                            ▼
                             ┌──────────────────────────────┐
                             │   LaTeX Generator            │
                             └──────────────┬───────────────┘
                                            │
                                            ▼
                             ┌──────────────────────────────┐
                             │ Docker + TeX Live            │
                             │ pdflatex                     │
                             └──────────────┬───────────────┘
                                            │
                                            ▼
                             ┌──────────────────────────────┐
                             │ Customized Resume PDF        │
                             └──────────────┬───────────────┘
                                            │
                                            ▼
                             ┌──────────────────────────────┐
                             │ Naukri Resume Uploader       │
                             │ Playwright + Brave           │
                             └──────────────┬───────────────┘
                                            │
                                            ▼
                             ┌──────────────────────────────┐
                             │ Updated Naukri Profile       │
                             └──────────────────────────────┘
```

---

# Multi-Module Architecture

The project is structured as a Maven multi-module application.

```text
Job-application-assistant
│
├── ResumeTransformer
│
└── NaukriResumeUploader
```

### ResumeTransformer

Responsible for:

* Candidate data management
* Job-description processing
* Keyword extraction
* Keyword gap analysis
* AI-powered experience rewriting
* Resume assembly
* LaTeX generation
* PDF generation

### NaukriResumeUploader

Responsible for:

* Browser automation
* Persistent browser sessions
* Naukri profile navigation
* Login detection
* CAPTCHA detection
* Resume upload
* Upload verification

This separation keeps resume intelligence independent from browser automation.

---

# Tech Stack

| Technology           | Purpose                                           |
| -------------------- | ------------------------------------------------- |
| Java 17              | Primary programming language                      |
| Spring Boot          | Backend application framework                     |
| Spring MVC           | REST API layer                                    |
| Spring AI            | LLM integration                                   |
| Ollama               | Local/model-serving integration                   |
| Gemma                | Configured LLM                                    |
| Spring Data JPA      | Persistence layer                                 |
| Hibernate            | ORM                                               |
| MySQL                | Primary relational database                       |
| H2                   | Runtime database dependency / development support |
| Microsoft Playwright | Browser automation                                |
| Brave Browser        | Persistent browser session                        |
| LaTeX                | Resume document generation                        |
| pdfLaTeX             | PDF compilation                                   |
| Docker               | Isolated LaTeX compilation                        |
| TeX Live             | LaTeX runtime                                     |
| Maven                | Build and dependency management                   |
| Lombok               | Java boilerplate reduction                        |
| Springdoc OpenAPI    | API documentation                                 |

---

# AI Stack

The ResumeTransformer module uses:

```text
Spring AI 2.0.0
        │
        ▼
Spring AI ChatClient
        │
        ▼
Ollama
        │
        ▼
Gemma Model
```

Current configuration:

```properties
spring.ai.ollama.base-url=http://localhost:11434
spring.ai.ollama.chat.model=gemma4:e4b-mlx
```

Because the model is accessed through Spring AI's abstraction, the AI-specific logic remains separated from most of the application's business logic.

---

# Resume Generation Pipeline

```text
POST /api/resume/generate
            │
            ▼
ResumeGeneratorService
            │
            ▼
LatexGeneratorService
            │
            ▼
ResumeDataAssemblerService
            │
     ┌──────┼────────┬──────────┬──────────┐
     ▼      ▼        ▼          ▼          ▼
   User  Education Experience Skills    Projects
                      │
                      ▼
              Keyword Gap Analysis
                      │
                      ▼
              Effective Keywords
                      │
                      ▼
             Experience Rewriter
                      │
                      ▼
                  ResumeData
                      │
                      ▼
              LaTeX Generation
                      │
                      ▼
               PDF Generator
                      │
                      ▼
            Docker / pdflatex
                      │
                      ▼
               Resume PDF
```

---

# REST API

## User Details

### Save user information

```http
POST /user/save
```

Stores candidate information used during resume generation.

---

## Education

### Save education

```http
POST /edu/save
```

Stores candidate education information.

---

## Experience

### Create experience

```http
POST /api/experiences/create
```

Accepts a list of experience objects.

### Update experience

```http
PUT /api/experiences/{id}
```

### Delete experience

```http
DELETE /api/experiences/{id}
```

Experience records can contain the **Golden Source of Truth** used during AI rewriting.

---

# Technical Skills API

### Create technical skills

```http
POST /api/technical-skills/create
```

### Update technical skill

```http
PUT /api/technical-skills/{id}
```

### Delete technical skill

```http
DELETE /api/technical-skills/{id}
```

Skills are categorized by skill type before being rendered into the resume.

---

# Projects API

### Create projects

```http
POST /api/projects
```

### Get all projects

```http
GET /api/projects
```

### Get projects for a user

```http
GET /api/projects/user/{phoneNumber}
```

### Get project by ID

```http
GET /api/projects/{id}
```

### Delete project

```http
DELETE /api/projects/{id}
```

---

# Keyword API

## Extract JD Keywords

```http
POST /api/keywords/extract
Content-Type: text/plain
```

Request body:

```text
We are looking for a Java Backend Engineer with experience in
Spring Boot, microservices, Kafka, Docker and MySQL...
```

Conceptual response:

```json
[
  "Java",
  "Spring Boot",
  "Microservices",
  "Kafka",
  "Docker",
  "MySQL"
]
```

The actual returned keywords depend on the supplied job description and configured LLM.

---

## Keyword Gap Analysis

```http
POST /api/keywords/analyze
Content-Type: application/json
```

The endpoint analyzes JD keywords against candidate information and returns the application's keyword-analysis result.

---

# Resume Generation API

```http
POST /api/resume/generate
```

Parameters:

```text
phoneNumber
description
```

Example:

```http
POST /api/resume/generate?phoneNumber=<PHONE_NUMBER>&description=<JOB_DESCRIPTION>
```

The endpoint triggers the complete resume-generation pipeline.

Successful response:

```text
Resume generated successfully.
```

Generated PDFs are written under:

```text
generated-resumes/
```

with timestamp-based filenames.

---

# Project Structure

A simplified representation of the application architecture:

```text
Job-application-assistant/
│
├── pom.xml
│
├── ResumeTransformer/
│   │
│   ├── pom.xml
│   └── src/main/
│       ├── java/org/djsoftwares/resumetransformer/
│       │   │
│       │   ├── controller/
│       │   │   ├── EducationController.java
│       │   │   ├── ExperienceController.java
│       │   │   ├── KeywordExtractorController.java
│       │   │   ├── KeywordGapAnalysisController.java
│       │   │   ├── ProjectController.java
│       │   │   ├── ResumeGeneratorController.java
│       │   │   ├── TechnicalSkillController.java
│       │   │   └── UserDetailsController.java
│       │   │
│       │   ├── service/
│       │   │   ├── ExperienceService.java
│       │   │   ├── ExperienceReWritingService.java
│       │   │   ├── KeywordExtractorService.java
│       │   │   ├── LatexGeneratorService.java
│       │   │   ├── PdfGeneratorService.java
│       │   │   ├── ProjectService.java
│       │   │   ├── ResumeDataAssemblerService.java
│       │   │   ├── ResumeGeneratorService.java
│       │   │   ├── TechnicalSkillService.java
│       │   │   └── UserDetailsService.java
│       │   │
│       │   ├── repository/
│       │   ├── entity/
│       │   ├── DTO/
│       │   └── utils/
│       │
│       └── resources/
│           ├── application.properties
│           └── resumeSWE.tex
│
└── NaukriResumeUploader/
    │
    ├── pom.xml
    └── src/main/
        ├── java/com/naukri/updater/
        │   ├── NaukriResumeUploaderApplication.java
        │   ├── service/
        │   │   └── NaukriService.java
        │   └── util/
        │
        └── resources/
            └── application.properties
```

---

# Prerequisites

Install the following before running the project:

### Java

```bash
java -version
```

Java **17** is configured by the Maven projects.

### Maven

```bash
mvn -version
```

### Docker

```bash
docker --version
```

Docker is required for LaTeX-to-PDF compilation.

### MySQL

Create the database:

```sql
CREATE DATABASE resume_transformer_db;
```

### Ollama

The ResumeTransformer expects Ollama at:

```text
http://localhost:11434
```

The configured model is:

```text
gemma4:e4b-mlx
```

Ensure the model configured in `application.properties` is available in your Ollama environment before starting the application.

### Brave Browser

The Naukri automation currently launches Brave through a configured executable path and persistent user-data directory.

---

# Configuration

## ResumeTransformer

Configure:

```properties
spring.application.name=ResumeTransformer

spring.datasource.url=jdbc:mysql://localhost:3306/resume_transformer_db
spring.datasource.username=root
spring.datasource.password=${DB_PASSWORD}

spring.jpa.hibernate.ddl-auto=update

spring.ai.ollama.base-url=http://localhost:11434
spring.ai.ollama.chat.model=gemma4:e4b-mlx
```

Set the database password using an environment variable instead of committing it:

```bash
export DB_PASSWORD="your-password"
```

---

# Naukri Uploader Configuration

Example configuration:

```properties
brave.executable.path=<PATH_TO_BRAVE>

brave.user.data.dir=<BRAVE_USER_DATA_DIRECTORY>

resume.file.path=<GENERATED_RESUME_PATH>

naukri.profile.url=https://www.naukri.com/mnjuser/profile

naukri.manual.timeout.seconds=300

app.log.path=./naukri_updater.log

app.run.on.startup=false

server.port=8081
```

Machine-specific paths should not be committed to a public repository.

---

# Running the Project

## Clone

```bash
git clone <YOUR_REPOSITORY_URL>
cd Job-application-assistant
```

## Build

From the parent project:

```bash
mvn clean install
```

---

## Start Ollama

Ensure the Ollama service and configured model are available.

---

## Start ResumeTransformer

```bash
cd ResumeTransformer
mvn spring-boot:run
```

---

## Start NaukriResumeUploader

From another terminal:

```bash
cd NaukriResumeUploader
mvn spring-boot:run
```

The uploader is configured separately from ResumeTransformer.

---

# Manual Naukri Upload Trigger

The uploader supports triggering an upload immediately when the application starts.

Set:

```properties
app.run.on.startup=true
```

When enabled, the application's `CommandLineRunner` invokes the resume upload process during startup.

For normal startup:

```properties
app.run.on.startup=false
```

---

# Browser Automation Workflow

```text
Start NaukriResumeUploader
          │
          ▼
Launch Persistent Brave Context
          │
          ▼
Open Naukri Profile
          │
          ▼
   CAPTCHA Present?
       /       \
     Yes        No
      │          │
      ▼          │
Manual Solve     │
      └────┬─────┘
           ▼
     Logged In?
       /     \
     No       Yes
      │        │
      ▼        │
Manual Login   │
      └────┬───┘
           ▼
Open Profile
           │
           ▼
Click "Update resume"
           │
           ▼
Locate Resume Input
           │
           ▼
Upload Resume
           │
           ▼
Wait for Confirmation
           │
           ▼
Verify Upload
```

---

# Design Principles

## Grounded AI Generation

The AI should customize how existing experience is expressed rather than manufacture experience the candidate does not have.

The **Golden Source of Truth** acts as the grounding information for experience rewriting.

## Separation of Responsibilities

Resume generation and browser automation are separate Maven modules.

```text
ResumeTransformer
       │
       └── Resume Intelligence

NaukriResumeUploader
       │
       └── Browser Automation
```

## Structured Candidate Data

Resume information is stored as structured application data instead of treating an existing PDF as the only source of candidate information.

## Deterministic Rendering

AI is used for content transformation, while document formatting remains controlled through a predefined LaTeX template.

## Human-in-the-Loop Authentication

CAPTCHAs and expired login sessions require manual user interaction rather than automated bypassing.

---

# Security Considerations

Do not commit:

```text
Database passwords
API credentials
Authentication tokens
Browser cookies
Personal browser profiles
Generated resumes containing personal information
Machine-specific absolute paths
```

Recommended `.gitignore` additions:

```gitignore
# Secrets
.env
*.env

# Generated resumes
generated-resumes/
*.pdf

# Logs
*.log

# IDE
.idea/
.vscode/
*.iml

# Maven
target/

# OS
.DS_Store

# Local configuration
application-local.properties
```

Sensitive configuration should preferably be supplied through environment variables or local configuration files excluded from Git.

---

# Current Capabilities

```text
                    Job Application Assistant
                              │
              ┌───────────────┴────────────────┐
              │                                │
              ▼                                ▼
       Resume Intelligence              Job Portal Automation
              │                                │
     ┌────────┼─────────┐                      │
     ▼        ▼         ▼                      ▼
 Keyword   Keyword   Experience             Naukri
Extraction Analysis  Rewriting              Upload
     │        │         │                      │
     └────────┼─────────┘              ┌───────┼────────┐
              ▼                        ▼       ▼        ▼
        Resume Assembly              Login  CAPTCHA  Verification
              │
              ▼
        LaTeX Generation
              │
              ▼
       Docker + TeX Live
              │
              ▼
         Resume PDF
```

---

# Roadmap

Potential directions for extending the platform include:

* [ ] Connect generated resumes directly to the Naukri uploader
* [ ] Add automated job-description ingestion
* [ ] Add configurable resume templates
* [ ] Add resume/JD match scoring
* [ ] Add ATS-oriented resume analysis
* [ ] Add cover-letter generation
* [ ] Add application tracking
* [ ] Add job discovery integrations
* [ ] Add centralized exception handling
* [ ] Add authentication and multi-user support
* [ ] Add automated tests for the resume-generation pipeline
* [ ] Containerize the complete application
* [ ] Replace machine-specific browser configuration with portable configuration
* [ ] Add frontend/dashboard
* [ ] Add resume generation history
* [ ] Add job-specific resume versioning
* [ ] Add observability and structured logging

---

# Project Status

**Under active development.**

The current implementation demonstrates an end-to-end foundation for:

```text
Job Description
      ↓
AI Keyword Analysis
      ↓
Candidate Skill Validation
      ↓
Grounded Experience Rewriting
      ↓
Customized Resume
      ↓
LaTeX
      ↓
PDF
      ↓
Naukri Resume Update
```

The long-term goal is to evolve the project into a broader **AI-powered Job Application Assistant** that can help manage the resume customization and job-application workflow while keeping the candidate in control of generated information and authentication-sensitive actions.

---

## Built With

**Java • Spring Boot • Spring AI • Ollama • Gemma • MySQL • Spring Data JPA • Playwright • Brave • Docker • LaTeX • TeX Live • Maven**
