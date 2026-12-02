# Service Request and Approval Guidelines

SYNTHETIC TRAINING DOCUMENT - fictional data, not an official bank publication

Version: 1.4
Effective date: 1 September 2026
Owner: Branch Operations
Classification: Internal - Branch Staff

## Purpose

This guideline explains when a branch employee must raise a service request, which information each request must contain, and how supervisor approval works. Service requests create an auditable record for consequential actions such as card replacement, digital banking unlocks, account reactivation and documentation requests.

## Request Categories

- Card service inquiry: lost, stolen or damaged card replacement, PIN reset, and temporary limit changes. Required: customer ID, card type, last 4 digits of the card, issue type.
- Digital banking support: locked internet banking profiles, activation problems, OTP not received, device change. Required: customer ID, channel, issue type, registered mobile number.
- Account service inquiry: statements, balance certificates, dormant account reactivation and account closure. Required: customer ID, 13-digit account number, service type.
- Request requiring additional documentation: expired national ID, missing proof of address or income, and power of attorney checks. Required: customer ID, document type and reason.

## Lifecycle

Every request starts as a DRAFT that only the creating employee can edit. When submitted, it is validated and moves to PENDING_APPROVAL. A supervisor then approves it, rejects it with a reason, or edits and approves it. Approved requests are executed by the system and move to EXECUTED. Rejected requests are closed and cannot be resubmitted; a new request must be created.

## Approval Rules

- Only supervisors can approve, reject or edit requests submitted by employees.
- A supervisor cannot approve a request they created themselves; another supervisor must decide.
- The supervisor's identity, decision, timestamp and any changes are recorded in the audit history.
- A request can be executed only once. A second execution attempt is blocked and recorded.

## Data Protection

Requests must contain only the minimum data needed. Never record full card numbers, PINs, CVVs, passwords or OTPs. Use the last 4 digits of the card only.

## Service Levels

Supervisors should review pending requests within 4 working hours. Card replacement and digital banking unlock requests have priority and should be reviewed within 1 working hour.
