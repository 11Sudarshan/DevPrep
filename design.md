# devPrep — Style Reference
> Editorial clarity meets intelligent interview workflows — a calm, focused AI interview preparation experience.

**Theme:** light

devPrep is designed as a **thinking-first interface** for developers preparing for interviews.  
It blends **editorial reading experience** with **structured interview interaction**, ensuring clarity, focus, and minimal distraction.

The system pairs:
- **PP Editorial New (serif)** → authority, learning, and guidance  
- **Switzer (sans-serif)** → usability, interaction, and structure  

Surfaces are soft, warm, and rounded — reinforcing a **low-stress, high-focus environment**.

---

## Tokens — Colors

| Name | Value | Token | Role |
|------|-------|-------|------|
| Obsidian | `#000000` | `--color-obsidian` | Primary text, interview questions, critical feedback |
| Graphite | `#333333` | `--color-graphite` | Secondary text, borders |
| Slate | `#7b7b7b` | `--color-slate` | Explanations, helper text |
| Mist | `#bcbcbc` | `--color-mist` | Subtle dividers |
| Silver | `#d6d6d6` | `--color-silver` | Input borders |
| Bone | `#f5f2f0` | `--color-bone` | Warm background sections |
| Paper | `#ffffff` | `--color-paper` | Main canvas |
| Lilac Bloom | `#f1ccff` | `--color-lilac-bloom` | Primary accent (questions, CTA) |
| Sky Veil | `#91e0ff` | `--color-sky-veil` | Feedback, insights |

---

## Tokens — Typography

### Switzer (Primary UI Font)
- Used for:
  - Questions
  - Answers
  - Chat UI
  - Buttons / labels
- Weights: 400, 500, 600  
- Substitute: `Inter`

---

### PP Editorial New (Display Font)
- Used for:
  - Hero titles
  - Section headings
- Sizes: 48px, 62px  
- Substitute: `Playfair Display`

---

### Type Scale

| Role | Usage |
|------|------|
| caption | timestamps, metadata |
| body | answers, explanations |
| subheading | question headings |
| heading-sm | section titles |
| display | landing headline |
| display-lg | main hero |

---

## Tokens — Spacing & Shapes

- Base: 4px
- Comfortable spacing

### Border Radius

| Element | Value |
|---------|------|
| cards | 24px |
| pills | 32px |
| buttons | 10px |
| inputs | 10px |
| elevated cards | 42px |

---

## Components

---

### Editorial Display Heading
**Role:** Hero + major sections

Used for:
- “Prepare Like a Senior Engineer”
- “Your Interview Report”

---

### Primary CTA (Start Interview)
- Background: Lilac Bloom
- Text: Obsidian
- Use:
  - Start Interview
  - Generate Questions

---

### Secondary CTA
- Background: Obsidian
- Text: Paper
- Use:
  - Upload JD
  - Retry

---

### Skill Tag Pill
Represents extracted skills from JD.

Examples:
- Spring Boot
- SQL
- Microservices

---

### Interview Question Card
**Core UI element**

Displays:
- Question
- Difficulty
- Tags

Large rounded card with clean layout.

---

### Chat Interface

#### User Bubble
- Sky Veil background
- Right-aligned

#### AI Interviewer Bubble
- Bone/Paper background
- Left-aligned

Used for:
- Questions
- Feedback
- Follow-ups

---

### Evaluation Card
**Key feature component**

Displays:
- Score (1–10)
- Missing concepts
- Improvements

Structured sections inside a card.

---

### Feedback Highlight Card
Used for:
- Important insights
- Weak areas
- Summary feedback

Gradient: Lilac Bloom → soft purple

---

### Job Description Upload Card

Used for:
- Uploading JD

Features:
- Drag & drop
- Clean border
- Minimal UI

---

### Knowledge Insight Card

Used for:
- Showing ideal answers
- Explaining missing concepts

---

### Section Label

Used for:
- Extracted skills
- Interview session
- Summary

---

## Do’s and Don’ts

### ✅ Do
- Use serif headlines sparingly for authority
- Keep UI calm and readable
- Use Lilac Bloom for focus elements
- Maintain spacing for clarity
- Show structured feedback clearly

---

### ❌ Don’t
- Don’t overcrowd UI
- Don’t use serif in chat or inputs
- Don’t use too many colors
- Don’t display long unstructured text

---

## Surfaces

| Level | Purpose |
|------|--------|
| Paper | base |
| Bone | secondary |
| Lilac Bloom | CTA / highlight |
| Sky Veil | feedback |

---

## Interaction Design

### Interview Flow

1. Upload Job Description  
2. Extract skills  
3. Start interview  
4. Answer questions  
5. Receive feedback  
6. Final summary  

---

### Feedback Flow

Always show:
- Score  
- Missing topics  
- Correct explanation  

---

## Layout

### Landing Page
- Headline (serif)
- CTA (Start)

---

### Interview Page
- Chat UI centered
- Optional sidebar (skills + progress)

---

### Feedback Page
- Score summary
- Weak areas
- Suggestions

---

## Imagery

- Focus on UI screenshots
- No stock images
- Minimal icons

---

## Design Philosophy

> Calm interface + structured feedback = better learning

devPrep is not a flashy app — it is a **thinking tool for developers preparing for interviews**.