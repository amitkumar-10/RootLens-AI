package com.rootlens.backend.investigation.engine;

import com.rootlens.backend.investigation.queue.InvestigationJob;

public interface InvestigationEngine {

    void investigate(InvestigationJob job);
}