export interface Subscription {
  id: number;
  courseKey: string;
  courseName: string;
  professorName: string;
  active: boolean;
  createdAt: string;
}

export interface SubscriptionRequest {
  courseKey: string;
}
