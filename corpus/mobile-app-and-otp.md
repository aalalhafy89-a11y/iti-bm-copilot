# Mobile Banking App and OTP Troubleshooting

SYNTHETIC TRAINING DOCUMENT - fictional data, not an official bank publication

Version: 1.8
Effective date: 1 May 2026
Owner: Digital Banking Department
Classification: Internal - Branch Staff

## Activation

The mobile banking app can be activated by any customer registered for internet banking. On first login the app sends a one-time password (OTP) by SMS to the registered mobile number. Only one device can be active per customer at a time.

## OTP Not Received

If a customer does not receive the OTP, the employee checks the following in order:

1. The mobile number registered in the core system matches the customer's current number.
2. The customer's phone has network coverage and SMS storage is not full.
3. The customer has not exceeded 5 OTP requests within 30 minutes; after 5 requests OTP sending is paused for 30 minutes.

If the registered number is wrong, the customer must update it at the branch with an original national ID. The update takes effect after 24 hours, during which digital transfers are blocked as a fraud-prevention cooling period.

If the number is correct and the OTP still does not arrive after the pause, the employee raises a digital banking service request with issue type OTP_NOT_RECEIVED.

## Device Change

When a customer changes their phone, they log in on the new device and confirm with an OTP. The old device is deactivated automatically. After a device change, transfers to new beneficiaries are limited to EGP 10,000 for the first 48 hours.

If the customer no longer has access to the registered SIM card, a device change request (issue type DEVICE_CHANGE) must be raised at the branch after identity verification.

## Biometric Login

Customers may enable fingerprint or face login after their first successful password login. Biometric login is disabled automatically when a new fingerprint or face is enrolled on the phone.

## Fraud Warnings

Employees must remind customers that the bank never calls or messages customers to ask for their OTP, PIN or password. Customers who shared an OTP with a caller must be advised to block their cards and change their password immediately, and the case must be reported to the Fraud unit.
