package ci553.happyshop.client.picker;

public class PickerController {
    public PickerModel pickerModel;

    public boolean doPickNextOrder()  {
        return pickerModel.doPickNextOrder();
    }
    public void doCollected()  {
        pickerModel.doCollected();
    }

    public boolean doReadyForCollection() {
        return pickerModel.doReadyForCollection();
    }

    public boolean verifyCollection(String reference) {
        return pickerModel.verifyCollection(reference);
    }
}
