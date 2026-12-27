import { Component, ElementRef, inject, OnDestroy, signal, viewChild } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MarkdownComponent } from 'ngx-markdown';
import { Subscription } from 'rxjs';
import { BotService, ChatStreamError } from '../services/bot/bot-service';
import { AuthService } from '../core/auth/auth.service';

export interface ChatMessage {
  id: number;
  role: 'user' | 'assistant';
  content: string;
  timestamp: Date;
  isStreaming?: boolean;
  isError?: boolean;
}

@Component({
  imports: [ReactiveFormsModule, MarkdownComponent, DatePipe],
  selector: 'app-bot-ui',
  styleUrl: './bot-ui.css',
  templateUrl: './bot-ui.html',
  standalone: true,
})
export class BotUi implements OnDestroy {
  private readonly botService = inject(BotService);
  private readonly authService = inject(AuthService);
  private readonly fb = inject(FormBuilder);
  private activeSubscription: Subscription | null = null;
  private nextMessageId = 1;

  readonly messagesContainer = viewChild<ElementRef<HTMLDivElement>>('messagesContainer');

  readonly suggestedPrompts: string[] = [
    'List all registered customers',
    'Give me a summary of all bank accounts',
    'Which accounts have the highest balance?',
    'Compare current and saving accounts',
  ];

  messages = signal<ChatMessage[]>([]);
  response = signal<string>('');
  isLoading = signal<boolean>(false);

  askForm = this.fb.group({
    question: ['', Validators.required],
  });

  ngOnDestroy(): void {
    this.activeSubscription?.unsubscribe();
  }

  usePrompt(prompt: string): void {
    if (this.isLoading()) return;
    this.askForm.patchValue({ question: prompt });
    this.askStream();
  }

  clearChat(): void {
    this.activeSubscription?.unsubscribe();
    this.activeSubscription = null;
    this.messages.set([]);
    this.response.set('');
    this.isLoading.set(false);
  }

  ask(): void {
    if (this.askForm.invalid || this.isLoading()) {
      return;
    }

    const question = this.askForm.value.question?.trim();
    if (!question) return;

    this.askForm.reset();
    this.appendUserMessage(question);
    const assistantId = this.appendAssistantPlaceholder();

    this.isLoading.set(true);
    this.activeSubscription?.unsubscribe();

    const conversationId = this.authService.username() || 'admin';
    this.activeSubscription = this.botService.chat(question, conversationId).subscribe({
      next: (res) => {
        this.response.set(res);
        this.updateMessage(assistantId, { content: res, isStreaming: false });
        this.isLoading.set(false);
        this.scrollToBottom();
      },
      error: (err) => {
        console.error('Chat error:', err);
        this.updateMessage(assistantId, {
          content: 'Sorry, I could not reach the banking assistant service. Please try again.',
          isStreaming: false,
          isError: true,
        });
        this.isLoading.set(false);
      },
    });
  }

  askStream(): void {
    if (this.askForm.invalid || this.isLoading()) return;

    const question = this.askForm.value.question?.trim();
    if (!question) return;

    this.askForm.reset();
    this.response.set('');
    this.appendUserMessage(question);
    const assistantId = this.appendAssistantPlaceholder();

    this.isLoading.set(true);
    this.activeSubscription?.unsubscribe();

    const conversationId = this.authService.username() || 'admin';
    this.activeSubscription = this.botService.chatStream(question, conversationId).subscribe({
      next: (chunk) => {
        this.response.update((current) => current + chunk);
        this.messages.update((list) =>
          list.map((msg) =>
            msg.id === assistantId ? { ...msg, content: msg.content + chunk } : msg
          )
        );
        this.scrollToBottom();
      },
      complete: () => {
        this.messages.update((list) =>
          list.map((msg) =>
            msg.id === assistantId
              ? {
                  ...msg,
                  content: msg.content || 'No response received from the assistant.',
                  isStreaming: false,
                }
              : msg
          )
        );
        this.isLoading.set(false);
        this.scrollToBottom();
      },
      error: (err) => {
        console.error('Streaming error:', err);
        this.updateMessage(assistantId, {
          content: this.formatStreamError(err),
          isStreaming: false,
          isError: true,
        });
        this.isLoading.set(false);
      },
    });
  }

  private formatStreamError(err: unknown): string {
    if (err instanceof ChatStreamError) {
      if (err.status === 401) {
        return 'Your session has expired. Please sign in again to use the AI Assistant.';
      }
      if (err.status === 403) {
        return 'Access denied. Only ADMIN users are authorized to use the AI Assistant.';
      }
      if (err.status === 404) {
        return 'AI Assistant endpoint was not found (HTTP 404). Please verify the API Gateway route configuration.';
      }
      if (err.status) {
        return `AI Assistant streaming failed (HTTP ${err.status}). Please try again.`;
      }
    }
    return 'Sorry, an error occurred while streaming the response. Please try again.';
  }

  private appendUserMessage(content: string): void {
    this.messages.update((list) => [
      ...list,
      {
        id: this.nextMessageId++,
        role: 'user',
        content,
        timestamp: new Date(),
      },
    ]);
    this.scrollToBottom();
  }

  private appendAssistantPlaceholder(): number {
    const id = this.nextMessageId++;
    this.messages.update((list) => [
      ...list,
      {
        id,
        role: 'assistant',
        content: '',
        timestamp: new Date(),
        isStreaming: true,
      },
    ]);
    this.scrollToBottom();
    return id;
  }

  private updateMessage(id: number, patch: Partial<ChatMessage>): void {
    this.messages.update((list) =>
      list.map((msg) => (msg.id === id ? { ...msg, ...patch } : msg))
    );
  }

  private scrollToBottom(): void {
    queueMicrotask(() => {
      const container = this.messagesContainer()?.nativeElement;
      if (container) {
        container.scrollTop = container.scrollHeight;
      }
    });
  }
}
