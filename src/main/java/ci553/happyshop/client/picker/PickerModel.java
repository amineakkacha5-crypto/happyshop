package ci553.happyshop.client.picker;

import ci553.happyshop.orderManagement.OrderHub;
import ci553.happyshop.orderManagement.OrderState;

import java.beans.PropertyChangeListener;
import java.beans.PropertyChangeSupport;
import java.util.Map;
import java.util.TreeMap;

/** Picker workflow; OrderHub is the single source of truth for order ownership. */
public class PickerModel {
    public record ViewState(String orderMapText, String orderDetailText) {}

    /** Optional direct view adapter retained for standalone coursework launches. */
    public PickerView pickerView;
    private final OrderHub orderHub = OrderHub.getOrderHub();
    private final PropertyChangeSupport changes = new PropertyChangeSupport(this);
    private final TreeMap<Integer, OrderState> orderMap = new TreeMap<>();
    private int assignedOrderId;
    private String assignedOrderDetailText = "";

    public void addPropertyChangeListener(PropertyChangeListener listener) {
        changes.addPropertyChangeListener(listener);
    }

    public boolean doPickNextOrder() {
        if (assignedOrderId != 0) return true;
        for (Map.Entry<Integer, OrderState> entry : orderMap.entrySet()) {
            if (entry.getValue() == OrderState.ORDERED) {
                assignedOrderId = entry.getKey();
                if (orderHub.requestOrderStateChange(assignedOrderId, OrderState.PROGRESSING, this)) {
                    return true;
                }
                assignedOrderId = 0;
            }
        }
        assignedOrderDetailText = "No unclaimed orders are waiting.";
        updatePickerView();
        return false;
    }

    public void doCollected() {
        if (assignedOrderId == 0) return;
        if (orderHub.requestOrderStateChange(assignedOrderId, OrderState.COLLECTED, this)) {
            assignedOrderId = 0;
            assignedOrderDetailText = "";
            updatePickerView();
        }
    }

    public boolean doReadyForCollection() {
        if (assignedOrderId == 0 || !orderHub.requestOrderStateChange(
                assignedOrderId, OrderState.READY_FOR_COLLECTION, this)) return false;
        assignedOrderId = 0;
        assignedOrderDetailText = "";
        updatePickerView();
        return true;
    }

    public boolean verifyCollection(String reference) {
        return orderHub.markCollectedByReference(reference);
    }

    public void registerWithOrderHub() {
        orderHub.registerPickerModel(this);
    }

    public boolean ownsOrder(int orderId) {
        return assignedOrderId == orderId;
    }

    public void setOrderMap(TreeMap<Integer, OrderState> incoming) {
        orderMap.clear();
        incoming.forEach((id, state) -> {
            if (state == OrderState.ORDERED || state == OrderState.PROGRESSING) {
                orderMap.put(id, state);
            }
        });
        updatePickerView();
    }

    public void setOrderDetail(String orderDetail) {
        assignedOrderDetailText = orderDetail == null ? "" : orderDetail;
        updatePickerView();
    }

    private void updatePickerView() {
        String detail = assignedOrderDetailText.isBlank()
                ? "No order assigned. Choose an unclaimed order to begin."
                : assignedOrderDetailText;
        ViewState state = new ViewState(buildOrderMapText(), detail);
        changes.firePropertyChange("viewState", null, state);
        if (pickerView != null) pickerView.update(state.orderMapText(), state.orderDetailText());
    }

    private String buildOrderMapText() {
        if (orderMap.isEmpty()) return "No active orders are available.";
        StringBuilder text = new StringBuilder();
        orderMap.forEach((id, state) -> text.append(id).append("    ")
                .append(state).append(System.lineSeparator()));
        return text.toString();
    }
}
