-- Global time order for bounded cleanup, independent of device and check.
CREATE INDEX idx_check_results_retention ON check_results (checked_at, id);
CREATE INDEX idx_metrics_retention ON metrics (collected_at, id);
