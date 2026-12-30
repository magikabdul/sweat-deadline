-- When the application first saw a challenge or a badge as earned. The e-mails name what was first seen after the
-- previous e-mail went out, so each earned badge is named exactly once, in the first e-mail that can know it.
-- NULL: earned before this column existed (or imported already earned), so already reported.
ALTER TABLE challenge ADD COLUMN earned_seen_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE badge ADD COLUMN earned_seen_at TIMESTAMP WITH TIME ZONE;
