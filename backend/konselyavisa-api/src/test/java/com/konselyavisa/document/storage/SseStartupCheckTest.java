package com.konselyavisa.document.storage;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.DefaultApplicationArguments;

@ExtendWith(MockitoExtension.class)
class SseStartupCheckTest {

    @Mock
    private SseObjectMaintenance maintenance;

    @Test
    void startupRewriteRunsWhenFlagEnabled() {
        StorageProperties properties = new StorageProperties();
        properties.setSseRewriteOnStartup(true);
        when(maintenance.rewriteUnencryptedObjects()).thenReturn(2);
        when(maintenance.countUnencryptedObjects()).thenReturn(0);

        new SseStartupCheck(maintenance, properties).run(new DefaultApplicationArguments());

        verify(maintenance).rewriteUnencryptedObjects();
        verify(maintenance).countUnencryptedObjects();
    }

    @Test
    void startupRewriteFailsClosedWhenObjectsRemain() {
        StorageProperties properties = new StorageProperties();
        properties.setSseRewriteOnStartup(true);
        when(maintenance.rewriteUnencryptedObjects()).thenReturn(1);
        when(maintenance.countUnencryptedObjects()).thenReturn(1);

        assertThatThrownBy(() -> new SseStartupCheck(maintenance, properties).run(new DefaultApplicationArguments()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("unencrypted");
    }

    @Test
    void startupCheckDoesNotRewriteByDefault() {
        StorageProperties properties = new StorageProperties();
        when(maintenance.countUnencryptedObjects()).thenReturn(3);

        new SseStartupCheck(maintenance, properties).run(new DefaultApplicationArguments());

        verify(maintenance, never()).rewriteUnencryptedObjects();
        verify(maintenance).countUnencryptedObjects();
    }
}
