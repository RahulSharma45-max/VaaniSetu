package com.vaanisetu.semantic;

import com.vaanisetu.model.VoiceEvent;

public interface SemanticAuditor {
    SemanticFinding audit(VoiceEvent event);
}
