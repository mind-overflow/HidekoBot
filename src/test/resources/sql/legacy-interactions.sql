CREATE TABLE pending_disabled_messages (
    guild_id TEXT NOT NULL, channel_id TEXT NOT NULL,
    message_id TEXT NOT NULL, expiry_timestamp TEXT NOT NULL);
CREATE TABLE command_runners (
    guild_id TEXT NOT NULL, channel_id TEXT NOT NULL, message_id TEXT NOT NULL,
    user_id TEXT NOT NULL, channel_type TEXT NOT NULL);
CREATE TABLE urban_dictionary (
    message_id TEXT NOT NULL, page INTEGER NOT NULL, meanings TEXT NOT NULL,
    examples TEXT NOT NULL, contributors TEXT NOT NULL, dates TEXT NOT NULL, term TEXT NOT NULL);
CREATE INDEX idx_pending_expiry ON pending_disabled_messages(expiry_timestamp);
CREATE INDEX idx_pending_message ON pending_disabled_messages(message_id);
CREATE INDEX idx_command_runner_message ON command_runners(message_id);
CREATE INDEX idx_urban_message ON urban_dictionary(message_id);
