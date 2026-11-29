import { apiClient } from "@/lib/api/client";
import type { CreateCustomerRequest, CustomerResponse } from "../model/type";

export async function createCustomer(data: CreateCustomerRequest) {
  const response = await apiClient.post<CustomerResponse>("/api/customers", data);
  return response.data;
}
