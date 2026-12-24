import { Component, inject, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { Auth } from '../account/auth';
import { FeatureService } from '../features';
import { HistoryApi, HistoryEntry } from './history-api';

const DATE = new Intl.DateTimeFormat('vi-VN', { dateStyle: 'full', timeStyle: 'short' });

@Component({
  selector: 'app-history',
  imports: [RouterLink],
  templateUrl: './history.html',
  styleUrl: './history.css',
})
export class History {
  private readonly api = inject(HistoryApi);
  private readonly router = inject(Router);
  protected readonly auth = inject(Auth);

  protected readonly features = inject(FeatureService).features;
  protected readonly loginUrl = Auth.LOGIN_URL;
  /** undefined khi đang tải. */
  protected readonly entries = signal<HistoryEntry[] | undefined>(undefined);
  protected readonly error = signal('');

  constructor() {
    void this.load();
  }

  protected date(entry: HistoryEntry): string {
    return DATE.format(new Date(entry.joinedAt));
  }

  protected delete(entry: HistoryEntry): Promise<void> {
    return this.run(async () => {
      await firstValueFrom(this.api.delete(entry.id));
      this.entries.update((entries) => entries?.filter((other) => other !== entry));
    });
  }

  protected async deleteAll(): Promise<void> {
    if (confirm('Xoá toàn bộ lịch sử xem phim? Không lấy lại được.')) {
      await this.run(async () => {
        await firstValueFrom(this.api.deleteAll());
        this.entries.set([]);
      });
    }
  }

  protected async deleteAccount(): Promise<void> {
    if (confirm('Xoá tài khoản RapNha và toàn bộ lịch sử? Không lấy lại được.')) {
      await this.run(async () => {
        await this.auth.deleteAccount();
        await this.router.navigate(['/']);
      });
    }
  }

  private load(): Promise<void> {
    return this.run(async () => {
      const signedIn = await this.auth.accessToken();
      this.entries.set(signedIn ? await firstValueFrom(this.api.list()) : []);
    });
  }

  private async run(action: () => Promise<void>): Promise<void> {
    this.error.set('');
    try {
      await action();
    } catch {
      this.error.set('Chưa làm được. Bạn thử lại sau nhé.');
    }
  }
}
