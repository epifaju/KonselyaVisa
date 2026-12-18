-- Closure reads appointmentRequired from the frozen procedure version.
-- Default TRUE keeps the current visa (and any published version without an
-- explicit catalog decision) on the in-person appointment path.
ALTER TABLE procedure_versions
    ADD COLUMN appointment_required BOOLEAN NOT NULL DEFAULT TRUE;

-- Catalog: electronic / remote procedures do not require a deposit appointment.
UPDATE procedure_versions
SET appointment_required = FALSE
WHERE id IN (
    'b4444444-4444-4444-4444-444444444442',
    'b5555555-5555-5555-5555-555555555552',
    'b6666666-6666-6666-6666-666666666662'
);
